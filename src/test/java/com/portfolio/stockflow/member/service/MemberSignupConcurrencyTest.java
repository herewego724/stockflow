package com.portfolio.stockflow.member.service;

import com.portfolio.stockflow.member.domain.MemberRole;
import com.portfolio.stockflow.member.dto.SignupRequest;
import com.portfolio.stockflow.member.exception.DuplicateEmailException;
import com.portfolio.stockflow.member.repository.MemberRepository;
import com.portfolio.stockflow.support.PostgresTestConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import(PostgresTestConfiguration.class)
class MemberSignupConcurrencyTest {

    @Autowired
    private MemberService memberService;

    @Autowired
    private MemberRepository memberRepository;

    @Test
    void permitsOnlyOneConcurrentSignupForNormalizedEmail() throws Exception {
        List<SignupRequest> requests = List.of(
                new SignupRequest("race@example.com", "StockFlow-test-2026!", "회원 A"),
                new SignupRequest(" RACE@EXAMPLE.COM ", "StockFlow-test-2026!", "회원 B")
        );
        ExecutorService executor = Executors.newFixedThreadPool(requests.size());
        CountDownLatch ready = new CountDownLatch(requests.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();

        try {
            for (SignupRequest request : requests) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(15, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("동시 가입 시작 대기 시간을 초과했습니다.");
                    }
                    try {
                        memberService.signup(request);
                        return true;
                    } catch (DuplicateEmailException exception) {
                        return false;
                    }
                }));
            }

            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            int successCount = 0;
            for (Future<Boolean> result : results) {
                if (result.get(20, TimeUnit.SECONDS)) {
                    successCount++;
                }
            }

            assertEquals(1, successCount);
            assertEquals(1L, memberRepository.count());
            assertEquals(
                    MemberRole.USER,
                    memberRepository.findByEmail("race@example.com").orElseThrow().getRole()
            );
        } finally {
            start.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
            memberRepository.findByEmail("race@example.com").ifPresent(memberRepository::delete);
        }
    }
}
