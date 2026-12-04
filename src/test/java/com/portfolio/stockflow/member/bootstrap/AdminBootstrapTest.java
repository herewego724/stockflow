package com.portfolio.stockflow.member.bootstrap;

import com.portfolio.stockflow.member.domain.Member;
import com.portfolio.stockflow.member.domain.MemberRole;
import com.portfolio.stockflow.member.repository.MemberRepository;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;
import org.mockito.ArgumentCaptor;

class AdminBootstrapTest {

    private static final String EMAIL = "bootstrap@example.com";
    private static final String PASSWORD = "StockFlow-bootstrap-2026!";
    private static final ValidatorFactory VALIDATORS = Validation.buildDefaultValidatorFactory();

    private final MemberRepository repository = mock(MemberRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final ApplicationContextRunner contexts = new ApplicationContextRunner()
            .withUserConfiguration(AdminBootstrap.class)
            .withBean(MemberRepository.class, () -> repository)
            .withBean(PasswordEncoder.class, () -> encoder)
            .withBean(jakarta.validation.Validator.class, VALIDATORS::getValidator);

    @AfterAll
    static void closeValidators() {
        VALIDATORS.close();
    }

    @Test
    void disabledByDefaultWithoutRequiringCredentials() {
        contexts.run(context -> {
            assertEquals(0, context.getBeansOfType(AdminBootstrap.class).size());
            verifyNoInteractions(repository, encoder);
        });
    }

    @Test
    void createsNormalizedAdministratorWithEncodedPassword() {
        when(repository.findByEmail(EMAIL)).thenReturn(Optional.empty());
        when(encoder.encode(PASSWORD)).thenReturn("{bcrypt}test-hash");

        configured().withPropertyValues("stockflow.bootstrap.admin.email=  BOOTSTRAP@EXAMPLE.COM  ",
                        "stockflow.bootstrap.admin.name=  초기 운영자  ")
                .run(context -> {
                    context.getBean(AdminBootstrap.class).run(new DefaultApplicationArguments());
                    ArgumentCaptor<Member> saved = ArgumentCaptor.forClass(Member.class);
                    verify(repository).saveAndFlush(saved.capture());
                    assertEquals(EMAIL, saved.getValue().getEmail());
                    assertEquals(MemberRole.ADMIN, saved.getValue().getRole());
                    assertEquals("{bcrypt}test-hash", saved.getValue().getPasswordHash());
                    assertEquals("초기 운영자", saved.getValue().getName());
                });
    }

    @Test
    void explicitlyDisabledIgnoresIncompleteSettings() {
        contexts.withPropertyValues("stockflow.bootstrap.admin.enabled=false",
                "stockflow.bootstrap.admin.email=invalid").run(context -> {
            assertEquals(0, context.getBeansOfType(AdminBootstrap.class).size());
            verifyNoInteractions(repository, encoder);
        });
    }

    @Test
    void readsDocumentedEnvironmentVariablesAndDefaultName() {
        when(repository.findByEmail(EMAIL)).thenReturn(Optional.empty());
        when(encoder.encode(PASSWORD)).thenReturn("{bcrypt}environment-hash");
        contexts.withInitializer(context -> context.getEnvironment().getPropertySources().addFirst(
                        new SystemEnvironmentPropertySource("admin-bootstrap-test", Map.of(
                                "STOCKFLOW_BOOTSTRAP_ADMIN_ENABLED", "true",
                                "STOCKFLOW_BOOTSTRAP_ADMIN_EMAIL", EMAIL,
                                "STOCKFLOW_BOOTSTRAP_ADMIN_PASSWORD", PASSWORD))))
                .run(context -> {
                    context.getBean(AdminBootstrap.class).run(new DefaultApplicationArguments());
                    ArgumentCaptor<Member> saved = ArgumentCaptor.forClass(Member.class);
                    verify(repository).saveAndFlush(saved.capture());
                    assertEquals(EMAIL, saved.getValue().getEmail());
                    assertEquals("초기 관리자", saved.getValue().getName());
                    assertEquals(MemberRole.ADMIN, saved.getValue().getRole());
                });
    }

    @Test
    void existingAdministratorKeepsOriginalPasswordAndIdentity() {
        Member existing = Member.createAdministrator(EMAIL, "{bcrypt}original-hash", "기존 관리자");
        when(repository.findByEmail(EMAIL)).thenReturn(Optional.of(existing));
        configured().run(context -> {
            context.getBean(AdminBootstrap.class).run(new DefaultApplicationArguments());
            context.getBean(AdminBootstrap.class).run(new DefaultApplicationArguments());
            verify(repository, never()).saveAndFlush(any());
            verifyNoInteractions(encoder);
            assertEquals("{bcrypt}original-hash", existing.getPasswordHash());
            assertEquals("기존 관리자", existing.getName());
        });
    }

    @Test
    void existingUserIsNotPromotedAndPasswordIsNotOverwritten() {
        Member existing = new Member(EMAIL, "{bcrypt}user-hash", "일반 회원");
        when(repository.findByEmail(EMAIL)).thenReturn(Optional.of(existing));
        configured().run(context -> {
            IllegalStateException error = assertThrows(IllegalStateException.class,
                    () -> context.getBean(AdminBootstrap.class).run(new DefaultApplicationArguments()));
            assertFalse(error.toString().contains(PASSWORD));
            assertEquals(MemberRole.USER, existing.getRole());
            assertEquals("{bcrypt}user-hash", existing.getPasswordHash());
            verify(repository, never()).saveAndFlush(any());
            verifyNoInteractions(encoder);
        });
    }

    @Test
    void enabledWithoutCredentialsFailsBeforeAccessingDatabase() {
        contexts.withPropertyValues("stockflow.bootstrap.admin.enabled=true").run(context -> {
            assertThrows(IllegalStateException.class,
                    () -> context.getBean(AdminBootstrap.class).run(new DefaultApplicationArguments()));
            verifyNoInteractions(repository, encoder);
        });
    }

    @ParameterizedTest
    @MethodSource("invalidSettings")
    void rejectsInvalidSettingsWithoutPersistingOrExposingPassword(String property, String value) {
        configured().withPropertyValues("stockflow.bootstrap.admin." + property + "=" + value)
                .run(context -> {
                    IllegalStateException error = assertThrows(IllegalStateException.class,
                            () -> context.getBean(AdminBootstrap.class).run(new DefaultApplicationArguments()));
                    assertFalse(error.toString().contains(PASSWORD));
                    if (property.equals("password") && !value.isBlank()) {
                        assertFalse(error.toString().contains(value));
                    }
                    assertNull(error.getCause());
                    verifyNoInteractions(repository, encoder);
                });
    }

    private static Stream<Arguments> invalidSettings() {
        return Stream.of(
                Arguments.of("email", ""),
                Arguments.of("email", "invalid-email"),
                Arguments.of("email", "a".repeat(250) + "@example.com"),
                Arguments.of("password", ""),
                Arguments.of("password", "short"),
                Arguments.of("password", " ".repeat(12)),
                Arguments.of("password", "a".repeat(65)),
                Arguments.of("password", "가".repeat(25)),
                Arguments.of("name", ""),
                Arguments.of("name", "n".repeat(51))
        );
    }

    private ApplicationContextRunner configured() {
        return contexts.withPropertyValues("stockflow.bootstrap.admin.enabled=true",
                "stockflow.bootstrap.admin.email=" + EMAIL,
                "stockflow.bootstrap.admin.password=" + PASSWORD);
    }
}
