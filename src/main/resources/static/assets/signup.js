(() => {
    "use strict";

    const form = document.querySelector("#signup-form");
    const fields = document.querySelector("#signup-fields");
    const name = document.querySelector("#name");
    const email = document.querySelector("#email");
    const password = document.querySelector("#password");
    const confirm = document.querySelector("#password-confirm");
    const toggle = document.querySelector("#password-toggle");
    const label = document.querySelector("#signup-label");
    const notice = document.querySelector("#signup-notice");
    let busy = false;

    class HttpFailure extends Error {
        constructor(status) {
            super("Request failed");
            this.status = status;
        }
    }

    function setBusy(value) {
        busy = value;
        fields.disabled = value;
        form.setAttribute("aria-busy", String(value));
        label.textContent = value ? "가입 중…" : "회원가입";
        document.querySelector("#login-link").setAttribute("aria-disabled", String(value));
    }

    function showNotice(message) {
        notice.textContent = message;
        notice.hidden = false;
    }

    function clearNotice() {
        notice.hidden = true;
        notice.textContent = "";
        for (const input of [name, email, password, confirm]) input.removeAttribute("aria-invalid");
    }

    function validate() {
        name.value = name.value.trim();
        email.value = email.value.trim();
        if (!name.value || name.value.length > 50) return [name, "이름을 1~50자로 입력해 주세요."];
        if (!email.value || !email.validity.valid || email.value.length > 254) {
            return [email, "이메일 형식을 확인해 주세요."];
        }
        if (!password.value.trim() || password.value.length < 12 || password.value.length > 64) {
            return [password, "비밀번호를 12~64자로 입력해 주세요."];
        }
        if (new TextEncoder().encode(password.value).length > 72) {
            return [password, "비밀번호가 너무 깁니다. 한글이나 특수문자를 줄여 주세요."];
        }
        if (password.value !== confirm.value) return [confirm, "비밀번호가 일치하지 않습니다."];
        return null;
    }

    async function request(path, options = {}) {
        return fetch(path, {
            credentials: "same-origin", cache: "no-store", signal: AbortSignal.timeout(10000),
            ...options,
            headers: { Accept: "application/json", ...options.headers }
        });
    }

    form.addEventListener("submit", async event => {
        event.preventDefault();
        if (busy) return;
        clearNotice();
        const invalid = validate();
        if (invalid) {
            invalid[0].setAttribute("aria-invalid", "true");
            showNotice(invalid[1]);
            invalid[0].focus();
            return;
        }

        setBusy(true);
        let focusAfterSubmit = null;
        try {
            const tokenResponse = await request("/api/auth/csrf");
            if (!tokenResponse.ok) throw new HttpFailure(tokenResponse.status);
            const token = await tokenResponse.json();
            const response = await request("/api/auth/signup", {
                method: "POST",
                headers: { "Content-Type": "application/json", [token.headerName]: token.token },
                body: JSON.stringify({ name: name.value, email: email.value, password: password.value })
            });
            if (response.status !== 201) throw new HttpFailure(response.status);

            form.reset();
            password.type = "password";
            toggle.textContent = "보기";
            toggle.setAttribute("aria-label", "비밀번호 표시");
            toggle.setAttribute("aria-pressed", "false");
            document.querySelector("#signup-view").hidden = true;
            document.querySelector("#signup-success").hidden = false;
            document.querySelector(".access-panel").setAttribute("aria-labelledby", "success-heading");
            document.querySelector(".skip-link").href = "#success-heading";
            document.title = "가입 완료 · StockFlow";
            focusAfterSubmit = document.querySelector("#success-heading");
        } catch (error) {
            if (error instanceof HttpFailure && error.status === 409) {
                showNotice("이미 사용 중인 이메일입니다. 다른 이메일을 사용하거나 로그인해 주세요.");
                email.setAttribute("aria-invalid", "true");
                focusAfterSubmit = email;
            } else if (error instanceof HttpFailure && error.status === 400) {
                showNotice("이름·이메일·비밀번호의 입력 조건을 확인해 주세요.");
            } else if (error instanceof HttpFailure && error.status === 403) {
                showNotice("인증 정보가 만료되었습니다. 다시 시도해 주세요.");
            } else if (error instanceof HttpFailure) {
                showNotice("가입을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.");
            } else {
                showNotice("서버에 연결하지 못했습니다. 연결 상태를 확인하고 다시 시도해 주세요.");
            }
        } finally {
            setBusy(false);
            if (focusAfterSubmit) focusAfterSubmit.focus();
        }
    });

    toggle.addEventListener("click", () => {
        const visible = password.type === "password";
        password.type = visible ? "text" : "password";
        toggle.textContent = visible ? "숨기기" : "보기";
        toggle.setAttribute("aria-label", visible ? "비밀번호 숨기기" : "비밀번호 표시");
        toggle.setAttribute("aria-pressed", String(visible));
    });

    document.querySelector("#login-link").addEventListener("click", event => {
        if (busy) event.preventDefault();
    });

    async function initialize() {
        setBusy(true);
        label.textContent = "로그인 상태 확인 중…";
        try {
            const response = await request("/api/auth/me");
            if (response.ok) {
                window.location.replace("/");
                return;
            }
            if (response.status !== 401) throw new HttpFailure(response.status);
        } catch (error) {
            showNotice(error instanceof HttpFailure
                ? "로그인 상태를 확인하지 못했습니다. 잠시 후 다시 시도해 주세요."
                : "서버에 연결하지 못했습니다. 연결 상태를 확인하고 다시 시도해 주세요.");
        } finally {
            setBusy(false);
        }
    }

    initialize();
})();
