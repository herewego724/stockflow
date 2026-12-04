(() => {
    "use strict";

    const panel = document.querySelector(".create-panel");
    const form = document.querySelector("#create-form");
    const fields = document.querySelector("#create-fields");
    const state = document.querySelector("#create-state");
    const name = document.querySelector("#name");
    const price = document.querySelector("#price");
    const stock = document.querySelector("#stock");
    const notice = document.querySelector("#create-notice");
    const submit = document.querySelector("#create-button");
    let busy = false;
    let allowed = false;
    let finished = false;

    class HttpFailure extends Error {
        constructor(status) { super("Request failed"); this.status = status; }
    }

    function setBusy(value) {
        busy = value;
        panel.setAttribute("aria-busy", String(value));
        fields.disabled = value || !allowed || finished;
        document.querySelector("#retry-button").disabled = value;
        submit.textContent = value ? "처리 중…" : "상품 등록";
    }

    function showState(heading, description, { retry = false, login = false, list = false } = {}) {
        allowed = false;
        form.hidden = true;
        state.hidden = false;
        document.querySelector("#state-heading").textContent = heading;
        document.querySelector("#state-description").textContent = description;
        document.querySelector("#retry-button").hidden = !retry;
        document.querySelector("#login-link").hidden = !login;
        document.querySelector("#result-list-link").hidden = !list;
    }

    function showNotice(message) {
        notice.textContent = message;
        notice.hidden = false;
    }

    async function request(path, options = {}) {
        return fetch(path, { credentials: "same-origin", cache: "no-store", signal: AbortSignal.timeout(10000),
            ...options, headers: { Accept: "application/json", ...options.headers } });
    }

    async function checkMember() {
        const response = await request("/api/auth/me");
        if (response.status === 401) {
            document.querySelector("#account-name").textContent = "내 계정";
            document.querySelector("#account-role").textContent = "";
            showState("로그인이 필요합니다.", "관리자 계정으로 로그인한 뒤 상품을 등록해 주세요.", { login: true });
            return false;
        }
        if (!response.ok) throw new HttpFailure(response.status);
        const member = await response.json();
        document.querySelector("#account-name").textContent = member.name;
        document.querySelector("#account-role").textContent = member.role === "ADMIN" ? "관리자" : "일반 회원";
        if (member.role !== "ADMIN") {
            showState("관리자만 상품을 등록할 수 있습니다.", "상품 목록에서 등록된 상품과 재고를 확인해 주세요.", { list: true });
            return false;
        }
        allowed = true;
        return true;
    }

    async function initialize() {
        if (busy || finished) return;
        setBusy(true);
        showState("등록 권한을 확인하고 있어요.", "잠시만 기다려 주세요.");
        try {
            if (await checkMember()) { state.hidden = true; form.hidden = false; }
        } catch {
            showState("등록 권한을 확인하지 못했습니다.", "서버 연결 상태를 확인한 뒤 다시 시도해 주세요.", { retry: true });
        } finally { setBusy(false); }
    }

    function validate() {
        name.value = name.value.trim();
        price.value = price.value.trim();
        stock.value = stock.value.trim();
        if (!name.value || name.value.length > 100) return [name, "상품명을 1~100자로 입력해 주세요."];
        if (!/^\d{1,19}$/.test(price.value) || BigInt(price.value) > 9223372036854775807n) {
            return [price, "판매가는 0~9,223,372,036,854,775,807원의 정수로 입력해 주세요."];
        }
        if (!/^\d{1,10}$/.test(stock.value) || BigInt(stock.value) > 2147483647n) {
            return [stock, "초기 재고는 0~2,147,483,647개의 정수로 입력해 주세요."];
        }
        return null;
    }

    form.addEventListener("submit", async event => {
        event.preventDefault();
        if (busy || !allowed || finished) return;
        notice.hidden = true;
        for (const input of [name, price, stock]) input.removeAttribute("aria-invalid");
        const invalid = validate();
        if (invalid) {
            invalid[0].setAttribute("aria-invalid", "true");
            showNotice(invalid[1]);
            invalid[0].focus();
            return;
        }
        setBusy(true);
        let sent = false;
        try {
            // Recheck the current session in case another tab changed accounts.
            if (!await checkMember()) return;
            const tokenResponse = await request("/api/auth/csrf");
            if (!tokenResponse.ok) throw new HttpFailure(tokenResponse.status);
            const token = await tokenResponse.json();
            // Keep the full Java long range without converting the price to Number.
            const body = `{"name":${JSON.stringify(name.value)},"price":${BigInt(price.value)},"stockQuantity":${BigInt(stock.value)}}`;
            sent = true;
            const response = await request("/api/products", { method: "POST",
                headers: { "Content-Type": "application/json", [token.headerName]: token.token }, body });
            if (response.status !== 201) throw new HttpFailure(response.status);
            finished = true;
            form.hidden = true;
            state.hidden = true;
            document.querySelector("#create-success").hidden = false;
            document.querySelector("#success-description").textContent = `${name.value} 상품과 초기 재고 이력이 저장되었습니다.`;
            const match = /^\/api\/products\/([1-9]\d{0,18})$/.exec(response.headers.get("Location") || "");
            if (match && BigInt(match[1]) <= 9223372036854775807n) {
                const link = document.querySelector("#detail-link");
                link.href = `/product.html?id=${match[1]}&page=0&size=10`;
                link.hidden = false;
            }
            document.title = "상품 등록 완료 · StockFlow";
            document.querySelector("#success-heading").focus();
        } catch (error) {
            if (error instanceof HttpFailure && error.status === 401) {
                document.querySelector("#account-name").textContent = "내 계정";
                document.querySelector("#account-role").textContent = "";
                showState("로그인이 필요합니다.", "로그인이 만료되었습니다. 다시 로그인해 주세요.", { login: true });
            } else if (error instanceof HttpFailure && error.status === 403) {
                try {
                    if (await checkMember()) showNotice("등록 권한 또는 인증 정보가 변경되었습니다. 다시 시도해 주세요.");
                } catch {
                    showState("등록 권한을 확인하지 못했습니다.", "서버 연결 상태를 확인한 뒤 다시 시도해 주세요.", { retry: true });
                }
            } else if (error instanceof HttpFailure && error.status === 400) {
                showNotice("상품명·판매가·초기 재고의 입력 조건을 확인해 주세요.");
            } else if (sent) {
                // A lost response does not mean the transaction failed. Avoid a duplicate POST.
                finished = true;
                showState("등록 결과를 확인해 주세요.", "서버 응답을 확인하지 못했습니다. 중복 등록을 막기 위해 상품 목록에서 등록 여부를 먼저 확인해 주세요.", { list: true });
            } else {
                showNotice("서버에 연결하지 못했습니다. 입력 내용은 유지됩니다. 연결 상태를 확인한 뒤 다시 시도해 주세요.");
            }
        } finally { setBusy(false); }
    });

    document.querySelector("#retry-button").addEventListener("click", initialize);
    // A restored browser page must check its session again before showing the form.
    window.addEventListener("pageshow", event => { if (event.persisted) initialize(); });
    initialize();
})();
