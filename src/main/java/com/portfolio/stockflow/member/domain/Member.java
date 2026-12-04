package com.portfolio.stockflow.member.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.Locale;

@Entity
@Table(
        name = "members",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_members_email",
                columnNames = "email"
        )
)
public class Member {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 254, updatable = false)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(nullable = false, length = 50)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "member_role", nullable = false, length = 20)
    private MemberRole role;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected Member() {
    }

    public Member(String email, String passwordHash, String name) {
        String normalizedEmail = normalizeEmail(email);
        if (normalizedEmail.isBlank() || normalizedEmail.length() > 254) {
            throw new IllegalArgumentException("이메일을 확인해 주세요.");
        }
        if (passwordHash == null || passwordHash.isBlank() || passwordHash.length() > 255) {
            throw new IllegalArgumentException("비밀번호 해시가 올바르지 않습니다.");
        }
        if (name == null || name.isBlank() || name.strip().length() > 50) {
            throw new IllegalArgumentException("이름은 1~50자여야 합니다.");
        }

        this.email = normalizedEmail;
        this.passwordHash = passwordHash;
        this.name = name.strip();
        this.role = MemberRole.USER;
        this.createdAt = Instant.now();
    }

    public static String normalizeEmail(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }

    public static Member createAdministrator(String email, String passwordHash, String name) {
        Member administrator = new Member(email, passwordHash, name);
        administrator.role = MemberRole.ADMIN;
        return administrator;
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getName() {
        return name;
    }

    public MemberRole getRole() {
        return role;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
