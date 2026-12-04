package com.portfolio.stockflow.member.bootstrap;

import com.portfolio.stockflow.member.domain.Member;
import com.portfolio.stockflow.member.domain.MemberRole;
import com.portfolio.stockflow.member.dto.SignupRequest;
import com.portfolio.stockflow.member.repository.MemberRepository;
import jakarta.validation.Validator;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

@Component
@ConditionalOnProperty(prefix = "stockflow.bootstrap.admin", name = "enabled", havingValue = "true")
public class AdminBootstrap implements ApplicationRunner {

    private final Environment environment;
    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final Validator validator;

    public AdminBootstrap(Environment environment, MemberRepository memberRepository,
                          PasswordEncoder passwordEncoder, Validator validator) {
        this.environment = environment;
        this.memberRepository = memberRepository;
        this.passwordEncoder = passwordEncoder;
        this.validator = validator;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        SignupRequest request = new SignupRequest(
                environment.getProperty("stockflow.bootstrap.admin.email"),
                environment.getProperty("stockflow.bootstrap.admin.password"),
                environment.getProperty("stockflow.bootstrap.admin.name", "초기 관리자")
        );
        if (!validator.validate(request).isEmpty()) {
            // Do not include rejected values or validation exceptions containing credentials.
            throw new IllegalStateException(
                    "초기 관리자 설정을 확인해 주세요. 이메일, 비밀번호(12~64자), 이름(1~50자)이 필요합니다.");
        }
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException("초기 관리자 비밀번호는 UTF-8 기준 72바이트 이하여야 합니다.");
        }

        Member existing = memberRepository.findByEmail(request.email()).orElse(null);
        if (existing != null) {
            if (existing.getRole() != MemberRole.ADMIN) {
                throw new IllegalStateException(
                        "초기 관리자 이메일로 일반 회원이 이미 존재합니다. 다른 이메일을 설정해 주세요.");
            }
            return;
        }

        memberRepository.saveAndFlush(Member.createAdministrator(
                request.email(), passwordEncoder.encode(request.password()), request.name()));
    }
}
