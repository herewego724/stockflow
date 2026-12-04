package com.portfolio.stockflow.member.dto;

import com.portfolio.stockflow.member.domain.Member;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SignupRequest(
        @NotBlank(message = "이메일은 필수입니다.")
        @Email(message = "이메일 형식을 확인해 주세요.")
        @Size(max = 254, message = "이메일은 254자 이하여야 합니다.")
        String email,

        @NotBlank(message = "비밀번호는 필수입니다.")
        @Size(min = 12, max = 64, message = "비밀번호는 12~64자여야 합니다.")
        String password,

        @NotBlank(message = "이름은 필수입니다.")
        @Size(max = 50, message = "이름은 50자 이하여야 합니다.")
        String name
) {

    public SignupRequest {
        email = Member.normalizeEmail(email);
        name = name == null ? null : name.strip();
    }

    @Override
    public String toString() {
        return "SignupRequest[email=" + email + ", password=[PROTECTED], name=" + name + "]";
    }
}
