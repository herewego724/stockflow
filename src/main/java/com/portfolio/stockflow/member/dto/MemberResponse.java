package com.portfolio.stockflow.member.dto;

import com.portfolio.stockflow.member.domain.Member;
import com.portfolio.stockflow.member.domain.MemberRole;

import java.time.Instant;

public record MemberResponse(
        Long id,
        String email,
        String name,
        MemberRole role,
        Instant createdAt
) {

    public static MemberResponse from(Member member) {
        return new MemberResponse(
                member.getId(),
                member.getEmail(),
                member.getName(),
                member.getRole(),
                member.getCreatedAt()
        );
    }
}
