package com.portfolio.stockflow.member.service;

import com.portfolio.stockflow.member.domain.Member;
import com.portfolio.stockflow.member.repository.MemberRepository;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class MemberUserDetailsService implements UserDetailsService {

    private final MemberRepository memberRepository;

    public MemberUserDetailsService(MemberRepository memberRepository) {
        this.memberRepository = memberRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Member member = memberRepository.findByEmail(Member.normalizeEmail(username))
                .orElseThrow(() -> new UsernameNotFoundException("이메일 또는 비밀번호를 확인해 주세요."));

        return User.withUsername(member.getEmail())
                .password(member.getPasswordHash())
                .roles(member.getRole().name())
                .build();
    }
}
