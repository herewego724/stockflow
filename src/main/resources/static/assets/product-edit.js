(() => {
    "use strict";

    const params = new URLSearchParams(window.location.search);
    const rawId = params.get("id");
    const validId = params.getAll("id").length === 1 && /^[1-9]\d{0,18}$/.test(rawId || "")
        && BigInt(rawId) <= 9223372036854775807n;
    const productId = validId ? rawId : null;
    const rawPage = params.get("page") || "0";
    const page = /^(0|[1-9]\d{0,9})$/.test(rawPage) && Number(rawPage) <= 2147483647 ? Number(rawPage) : 0;
    const size = ["10", "20", "50"].includes(params.get("size")) ? params.get("size") : "10";
    const listParams = new URLSearchParams({ page: String(page), size });
    const query = (params.get("query") || "").trim();
    if (params.getAll("query").length === 1 && query.length <= 100 && query) listParams.set("query", query);
    if (!listParams.has("query") && params.getAll("stock").length === 1
            && ["OUT_OF_STOCK", "LOW_STOCK"].includes(params.get("stock"))) listParams.set("stock", params.get("stock"));
    const returnDashboard = params.getAll("return").length === 1 && params.get("return") === "dashboard";
    if (returnDashboard) listParams.set("return", "dashboard");
    const detailUrl = productId ? `/product.html?id=${productId}&${listParams}` : `/products.html?${listParams}`;
    for (const id of ["back-link", "cancel-link", "detail-link", "result-link"]) document.getElementById(id).href = detailUrl;
    if (!productId) document.querySelector("#back-link").textContent = "← 목록으로";

    const panel = document.querySelector(".edit-panel");
    const form = document.querySelector("#edit-form");
    const fields = document.querySelector("#edit-fields");
    const state = document.querySelector("#edit-state");
    const name = document.querySelector("#name");
    const price = document.querySelector("#price");
    const notice = document.querySelector("#edit-notice");
    const submit = document.querySelector("#save-button");
    let busy = false;
    let allowed = false;
    let loaded = false;
    let finished = false;

    class HttpFailure extends Error {
        constructor(status) { super("Request failed"); this.status = status; }
    }

    function setBusy(value) {
        busy = value;
        panel.setAttribute("aria-busy", String(value));
        fields.disabled = value || !allowed || !loaded || finished;
        document.querySelector("#retry-button").disabled = value;
        submit.textContent = value ? "처리 중…" : "변경사항 저장";
    }

    function showState(heading, description, { retry = false, login = false, result = false, clear = false } = {}) {
        allowed = false;
        form.hidden = true;
        state.hidden = false;
        if (clear) {
            form.reset();
            loaded = false;
            document.querySelector("#product-id").textContent = "";
            notice.hidden = true;
        }
        document.querySelector("#state-heading").textContent = heading;
        document.querySelector("#state-description").textContent = description;
        document.querySelector("#retry-button").hidden = !retry;
        document.querySelector("#login-link").hidden = !login;
        document.querySelector("#result-link").hidden = !result;
    }

    function requireAuthentication() {
        document.querySelector("#account-name").textContent = "내 계정";
        document.querySelector("#account-role").textContent = "";
        showState("로그인이 필요합니다.", "관리자 계정으로 로그인한 뒤 상품을 수정해 주세요.", { login: true, clear: true });
    }

    function missingProduct() {
        showState("상품을 찾을 수 없습니다.", "상품 목록에서 수정할 상품을 다시 선택해 주세요.", { clear: true });
    }

    function showNotice(message) { notice.textContent = message; notice.hidden = false; }

    async function request(path, options = {}) {
        return fetch(path, { credentials: "same-origin", cache: "no-store", signal: AbortSignal.timeout(10000),
            ...options, headers: { Accept: "application/json", ...options.headers } });
    }

    async function checkMember() {
        const response = await request("/api/auth/me");
        if (response.status === 401) { requireAuthentication(); return false; }
        if (!response.ok) throw new HttpFailure(response.status);
        const member = await response.json();
        document.querySelector("#account-name").textContent = member.name;
        document.querySelector("#account-role").textContent = member.role === "ADMIN" ? "관리자" : "일반 회원";
        if (member.role !== "ADMIN") {
            showState("관리자만 상품을 수정할 수 있습니다.", "상품 상세에서 상품 정보와 재고를 확인해 주세요.", { result: true, clear: true });
            return false;
        }
        allowed = true;
        return true;
    }

    async function initialize() {
        if (busy || finished) return;
        if (!productId) {
            showState("상품 번호를 확인해 주세요.", "상품 목록에서 수정할 상품을 다시 선택해 주세요.", { clear: true });
            setBusy(false);
            return;
        }
        setBusy(true);
        showState("상품 정보를 불러오는 중이에요.", "잠시만 기다려 주세요.");
        try {
            if (!await checkMember()) return;
            if (!loaded) {
                const response = await request(`/api/products/${productId}`);
                if (!response.ok) throw new HttpFailure(response.status);
                const product = JSON.parse(await response.text(), (key, value, context) => {
                    if (["id", "price"].includes(key) && typeof value === "number" && !Number.isSafeInteger(value)) {
                        if (!context?.source) throw new Error("Unsupported integer precision");
                        return BigInt(context.source);
                    }
                    return value;
                });
                if (String(product.id) !== productId || typeof product.name !== "string"
                        || !/^[0-9]{1,19}$/.test(String(product.price)) || BigInt(product.price) > 9223372036854775807n) {
                    throw new Error("Invalid product response");
                }
                document.querySelector("#product-id").textContent = `PRODUCT #${productId}`;
                name.value = product.name;
                price.value = String(product.price);
                loaded = true;
            }
            state.hidden = true;
            form.hidden = false;
        } catch (error) {
            if (error instanceof HttpFailure && error.status === 401) requireAuthentication();
            else if (error instanceof HttpFailure && error.status === 404) missingProduct();
            else showState("상품 정보를 불러오지 못했습니다.", "서버 연결 상태를 확인한 뒤 다시 시도해 주세요.", { retry: true });
        } finally { setBusy(false); }
    }

    function validate() {
        name.value = name.value.trim();
        price.value = price.value.trim();
        if (!name.value || name.value.length > 100) return [name, "상품명을 1~100자로 입력해 주세요."];
        if (!/^\d{1,19}$/.test(price.value) || BigInt(price.value) > 9223372036854775807n) {
            return [price, "판매가는 0~9,223,372,036,854,775,807원의 정수로 입력해 주세요."];
        }
        return null;
    }

    form.addEventListener("submit", async event => {
        event.preventDefault();
        if (busy || !allowed || !loaded || finished) return;
        notice.hidden = true;
        for (const input of [name, price]) input.removeAttribute("aria-invalid");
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
            if (!await checkMember()) return;
            const tokenResponse = await request("/api/auth/csrf");
            if (!tokenResponse.ok) throw new HttpFailure(tokenResponse.status);
            const token = await tokenResponse.json();
            const body = `{"name":${JSON.stringify(name.value)},"price":${BigInt(price.value)}}`;
            sent = true;
            const response = await request(`/api/products/${productId}`, { method: "PUT",
                headers: { "Content-Type": "application/json", [token.headerName]: token.token }, body });
            if (response.status !== 200) throw new HttpFailure(response.status);
            finished = true;
            form.hidden = true;
            state.hidden = true;
            document.querySelector("#edit-success").hidden = false;
            document.querySelector("#success-description").textContent = `${name.value} 상품의 이름과 판매가를 저장했습니다.`;
            document.title = "상품 수정 완료 · StockFlow";
            document.querySelector("#success-heading").focus();
        } catch (error) {
            if (error instanceof HttpFailure && error.status === 401) requireAuthentication();
            else if (error instanceof HttpFailure && error.status === 404) missingProduct();
            else if (error instanceof HttpFailure && error.status === 403) {
                try {
                    if (await checkMember()) showNotice("수정 권한 또는 인증 정보가 변경되었습니다. 다시 시도해 주세요.");
                } catch {
                    showState("수정 권한을 확인하지 못했습니다.", "연결 상태를 확인한 뒤 다시 시도해 주세요. 입력 내용은 유지됩니다.", { retry: true });
                }
            } else if (error instanceof HttpFailure && error.status === 400) {
                showNotice("상품명과 판매가의 입력 조건을 확인해 주세요.");
            } else if (sent) {
                finished = true;
                showState("저장 결과를 확인해 주세요.", "서버 응답을 확인하지 못했습니다. 상품 상세에서 변경사항이 저장되었는지 먼저 확인해 주세요.", { result: true });
            } else {
                showNotice("서버에 연결하지 못했습니다. 입력 내용은 유지됩니다. 연결 상태를 확인한 뒤 다시 시도해 주세요.");
            }
        } finally { setBusy(false); }
    });

    document.querySelector("#retry-button").addEventListener("click", initialize);
    window.addEventListener("pageshow", event => {
        if (event.persisted && !finished) { loaded = false; initialize(); }
    });
    initialize();
})();
