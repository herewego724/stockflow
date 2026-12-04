(() => {
    "use strict";

    const form = document.querySelector("#login-form");
    const credentials = document.querySelector("#credentials");
    const email = document.querySelector("#email");
    const password = document.querySelector("#password");
    const toggle = document.querySelector("#password-toggle");
    const loginLabel = document.querySelector("#login-label");
    const loginView = document.querySelector("#login-view");
    const memberView = document.querySelector("#member-view");
    const logoutButton = document.querySelector("#logout-button");
    const notice = document.querySelector("#notice");
    let busy = false;

    class HttpFailure extends Error {
        constructor(status) {
            super("Request failed");
            this.status = status;
        }
    }

    function setBusy(value, action = "login") {
        busy = value;
        credentials.disabled = value;
        logoutButton.disabled = value;
        form.setAttribute("aria-busy", String(value));
        loginLabel.textContent = value ? "로그인 중…" : "로그인";
        logoutButton.textContent = value && action === "logout" ? "로그아웃 중…" : "로그아웃";
    }

    function showNotice(message, tone = "error") {
        notice.textContent = message;
        notice.dataset.tone = tone;
        notice.hidden = false;
    }

    function clearNotice() {
        notice.hidden = true;
        notice.textContent = "";
        email.removeAttribute("aria-invalid");
        password.removeAttribute("aria-invalid");
    }

    function hidePassword() {
        password.type = "password";
        toggle.textContent = "보기";
        toggle.setAttribute("aria-label", "비밀번호 표시");
        toggle.setAttribute("aria-pressed", "false");
    }

    function showLogin() {
        document.querySelector(".access-panel").setAttribute("aria-labelledby", "login-heading");
        loginView.hidden = false;
        memberView.hidden = true;
        for (const id of ["member-name", "member-email", "member-role"]) {
            document.getElementById(id).textContent = "";
        }
        password.value = "";
        hidePassword();
        document.title = "로그인 · StockFlow";
    }

    function showMember(member, focus = false) {
        document.querySelector(".access-panel").setAttribute("aria-labelledby", "member-heading");
        loginView.hidden = true;
        memberView.hidden = false;
        document.querySelector("#member-name").textContent = member.name;
        document.querySelector("#member-email").textContent = member.email;
        document.querySelector("#member-role").textContent = member.role === "ADMIN" ? "관리자" : "일반 회원";
        password.value = "";
        hidePassword();
        document.title = "내 계정 · StockFlow";
        if (focus) document.querySelector("#member-heading").focus();
    }

    async function request(path, options = {}) {
        return fetch(path, {
            credentials: "same-origin",
            cache: "no-store",
            signal: AbortSignal.timeout(10000),
            ...options,
            headers: { Accept: "application/json", ...options.headers }
        });
    }

    async function currentMember() {
        const response = await request("/api/auth/me");
        if (response.status === 401) return null;
        if (!response.ok) throw new HttpFailure(response.status);
        return response.json();
    }

    async function submitWithCsrf(path, body) {
        const tokenResponse = await request("/api/auth/csrf");
        if (!tokenResponse.ok) throw new HttpFailure(tokenResponse.status);
        const token = await tokenResponse.json();
        const response = await request(path, {
            method: "POST",
            headers: { [token.headerName]: token.token },
            ...(body ? { body } : {})
        });
        if (!response.ok) throw new HttpFailure(response.status);
    }

    function explainError(error, action) {
        if (error instanceof HttpFailure) {
            if (error.status === 401 && action === "login") {
                return "이메일 또는 비밀번호를 확인해 주세요.";
            }
            if (error.status === 403) {
                return "인증 정보가 만료되었습니다. 다시 시도해 주세요.";
            }
            return "요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.";
        }
        return "서버에 연결하지 못했습니다. 연결 상태를 확인하고 다시 시도해 주세요.";
    }

    form.addEventListener("submit", async event => {
        event.preventDefault();
        if (busy) return;
        clearNotice();
        email.value = email.value.trim();
        const invalid = !email.value ? [email, "이메일을 입력해 주세요."]
            : !email.validity.valid ? [email, "이메일 형식을 확인해 주세요."]
            : !password.value ? [password, "비밀번호를 입력해 주세요."] : null;
        if (invalid) {
            invalid[0].setAttribute("aria-invalid", "true");
            showNotice(invalid[1]);
            invalid[0].focus();
            return;
        }

        setBusy(true);
        try {
            await submitWithCsrf("/api/auth/login", new URLSearchParams({
                email: email.value, password: password.value
            }));
            password.value = "";
            const member = await currentMember();
            if (member) showMember(member, true);
            else showNotice("로그인 상태를 확인하지 못했습니다. 다시 로그인해 주세요.");
        } catch (error) {
            showNotice(explainError(error, "login"));
            if (error instanceof HttpFailure && error.status === 401) {
                password.value = "";
                password.setAttribute("aria-invalid", "true");
            }
        } finally {
            setBusy(false);
            if (password.getAttribute("aria-invalid") === "true") password.focus();
        }
    });

    logoutButton.addEventListener("click", async () => {
        if (busy) return;
        clearNotice();
        setBusy(true, "logout");
        try {
            await submitWithCsrf("/api/auth/logout");
            showLogin();
            showNotice("로그아웃되었습니다.", "success");
        } catch (error) {
            showNotice(explainError(error, "logout"));
        } finally {
            setBusy(false);
        }
    });

    toggle.addEventListener("click", () => {
        const visible = password.type === "password";
        password.type = visible ? "text" : "password";
        toggle.textContent = visible ? "숨기기" : "보기";
        toggle.setAttribute("aria-label", visible ? "비밀번호 숨기기" : "비밀번호 표시");
        toggle.setAttribute("aria-pressed", String(visible));
    });

    async function initialize() {
        setBusy(true);
        loginLabel.textContent = "로그인 상태 확인 중…";
        try {
            const member = await currentMember();
            if (member) showMember(member);
            else showLogin();
        } catch (error) {
            showLogin();
            showNotice(explainError(error, "check"));
        } finally {
            setBusy(false);
        }
    }

    initialize();
})();
