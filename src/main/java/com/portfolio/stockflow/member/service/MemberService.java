package com.portfolio.stockflow.member.service;

import com.portfolio.stockflow.member.domain.Member;
import com.portfolio.stockflow.member.dto.MemberResponse;
import com.portfolio.stockflow.member.dto.SignupRequest;
import com.portfolio.stockflow.member.exception.DuplicateEmailException;
import com.portfolio.stockflow.member.repository.MemberRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

@Service
public class MemberService {

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;

    public MemberService(MemberRepository memberRepository, PasswordEncoder passwordEncoder) {
        this.memberRepository = memberRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public Optional<MemberResponse> findByEmail(String email) {
        return memberRepository.findByEmail(Member.normalizeEmail(email))
                .map(MemberResponse::from);
    }

    @Transactional
    public MemberResponse signup(SignupRequest request) {
        String email = Member.normalizeEmail(request.email());
        validatePassword(request.password());

        if (memberRepository.existsByEmail(email)) {
            throw new DuplicateEmailException();
        }

        Member member = new Member(
                email,
                passwordEncoder.encode(request.password()),
                request.name()
        );

        try {
            return MemberResponse.from(memberRepository.saveAndFlush(member));
        } catch (DataIntegrityViolationException exception) {
            for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
                if (cause instanceof ConstraintViolationException violation
                        && "uk_members_email".equals(violation.getConstraintName())) {
                    throw new DuplicateEmailException();
                }
            }
            throw exception;
        }
    }

    private void validatePassword(String password) {
        if (password == null || password.isBlank() || password.length() < 12
                || password.length() > 64) {
            throw new IllegalArgumentException("비밀번호는 12~64자여야 합니다.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("비밀번호는 UTF-8 기준 72바이트 이하여야 합니다.");
        }
    }
}
