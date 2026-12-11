(() => {
    "use strict";

    const params = new URLSearchParams(window.location.search);
    const rawId = params.get("id");
    const validId = params.getAll("id").length === 1 && /^[1-9]\d{0,18}$/.test(rawId || "")
        && BigInt(rawId) <= 9223372036854775807n;
    const productId = validId ? rawId : null;
    const rawPage = params.get("page") || "0";
    const returnPage = /^(0|[1-9]\d{0,9})$/.test(rawPage) && Number(rawPage) <= 2147483647 ? Number(rawPage) : 0;
    const returnSize = ["10", "20", "50"].includes(params.get("size")) ? params.get("size") : "10";
    const listParams = new URLSearchParams({ page: String(returnPage), size: returnSize });
    const query = (params.get("query") || "").trim();
    if (params.getAll("query").length === 1 && query.length <= 100 && query) listParams.set("query", query);
    if (!listParams.has("query") && params.getAll("stock").length === 1
            && ["OUT_OF_STOCK", "LOW_STOCK"].includes(params.get("stock"))) listParams.set("stock", params.get("stock"));
    document.querySelector("#back-to-list").href = `/products.html?${listParams}`;
    const returnDashboard = params.getAll("return").length === 1 && params.get("return") === "dashboard";
    if (returnDashboard) {
        document.querySelector("#back-to-list").href = "/dashboard.html";
        document.querySelector("#back-to-list").textContent = "← 대시보드로";
    }

    const panel = document.querySelector(".detail-panel");
    const info = document.querySelector("#product-info");
    const state = document.querySelector("#detail-state");
    const refresh = document.querySelector("#refresh-button");
    const retry = document.querySelector("#retry-button");
    const login = document.querySelector("#login-link");
    const edit = document.querySelector("#edit-product-link");
    const numbers = new Intl.NumberFormat("ko-KR");
    const stockResult = document.querySelector("#stock-result");
    let busy = false;
    let stockBusy = false;
    let authRequired = false;

    class HttpFailure extends Error {
        constructor(status) { super("Request failed"); this.status = status; }
    }

    async function request(path) {
        const response = await fetch(path, {
            credentials: "same-origin", cache: "no-store", headers: { Accept: "application/json" },
            signal: AbortSignal.timeout(10000)
        });
        if (!response.ok) throw new HttpFailure(response.status);
        return response;
    }

    function updateControls() {
        panel.setAttribute("aria-busy", String(busy));
        refresh.disabled = busy || stockBusy || authRequired || !productId;
        retry.disabled = busy;
    }

    function showState(heading, description, canRetry = false) {
        window.dispatchEvent(new CustomEvent("stockflow:product-cleared"));
        info.hidden = true;
        edit.hidden = true;
        edit.removeAttribute("href");
        for (const id of ["product-id", "product-name", "product-price", "product-stock", "product-status", "stock-description"]) {
            document.getElementById(id).textContent = "";
        }
        document.title = "상품 상세 · StockFlow";
        state.hidden = false;
        document.querySelector("#state-heading").textContent = heading;
        document.querySelector("#state-description").textContent = description;
        retry.hidden = !canRetry;
        login.hidden = true;
    }

    function render(product, member) {
        if (String(product.id) !== productId || typeof product.name !== "string") {
            throw new Error("Invalid product response");
        }
        document.querySelector("#product-id").textContent = `PRODUCT #${product.id}`;
        document.querySelector("#product-name").textContent = product.name;
        document.querySelector("#product-price").textContent = `${numbers.format(product.price)}원`;
        document.querySelector("#product-stock").textContent = `${numbers.format(product.stockQuantity)}개`;
        const empty = product.stockQuantity === 0;
        const badge = document.querySelector("#product-status");
        badge.textContent = empty ? "품절" : "재고 있음";
        badge.className = empty ? "stock-badge empty" : "stock-badge";
        document.querySelector("#stock-description").textContent = empty
            ? "현재 재고가 없는 상품입니다." : "등록된 상품의 현재 재고 수량입니다.";
        state.hidden = true;
        info.hidden = false;
        document.title = `${product.name} · StockFlow`;
        window.dispatchEvent(new CustomEvent("stockflow:product-ready", {
            detail: { productId, stockQuantity: product.stockQuantity, role: member.role }
        }));
    }

    function requireAuthentication() {
        stockResult.hidden = true;
        stockResult.textContent = "";
        authRequired = true;
        document.querySelector("#account-name").textContent = "내 계정";
        document.querySelector("#account-role").textContent = "";
        showState("로그인이 필요합니다.", "로그인한 뒤 상품 정보를 확인해 주세요.");
        login.hidden = false;
        updateControls();
    }

    function showMissingProduct() {
        stockResult.hidden = true;
        stockResult.textContent = "";
        showState("상품을 찾을 수 없습니다.", "존재하지 않는 상품입니다. 목록에서 다시 선택해 주세요.");
        updateControls();
    }

    async function loadProduct() {
        if (busy) return;
        if (!productId) {
            showState("상품 번호를 확인해 주세요.", "상품 목록에서 조회할 상품을 다시 선택해 주세요.");
            updateControls();
            return;
        }
        busy = true;
        authRequired = false;
        showState("상품을 불러오는 중이에요.", "잠시만 기다려 주세요.");
        updateControls();
        try {
            const member = await (await request("/api/auth/me")).json();
            document.querySelector("#account-name").textContent = member.name;
            document.querySelector("#account-role").textContent = member.role === "ADMIN" ? "관리자" : "일반 회원";
            const response = await request(`/api/products/${productId}`);
            const product = JSON.parse(await response.text(), (key, value, context) => {
                if (["id", "price"].includes(key) && typeof value === "number" && !Number.isSafeInteger(value)) {
                    if (!context?.source) throw new Error("Unsupported integer precision");
                    return BigInt(context.source);
                }
                return value;
            });
            render(product, member);
            if (member.role === "ADMIN") {
                edit.href = `/product-edit.html?id=${productId}&${listParams}${returnDashboard ? "&return=dashboard" : ""}`;
                edit.hidden = false;
            }
        } catch (error) {
            if (error instanceof HttpFailure && error.status === 401) {
                requireAuthentication();
            } else if (error instanceof HttpFailure && error.status === 404) {
                showMissingProduct();
            } else if (error instanceof HttpFailure && error.status === 403) {
                showState("상품을 조회할 권한이 없습니다.", "계정 정보를 확인한 뒤 다시 시도해 주세요.", true);
            } else {
                showState("상품을 불러오지 못했습니다.", "서버 연결 상태를 확인하고 다시 시도해 주세요.", true);
            }
        } finally {
            busy = false;
            updateControls();
        }
    }

    refresh.addEventListener("click", loadProduct);
    retry.addEventListener("click", loadProduct);
    window.addEventListener("stockflow:authentication-required", requireAuthentication);
    window.addEventListener("stockflow:product-missing", showMissingProduct);
    window.addEventListener("stockflow:stock-processing", event => {
        stockBusy = event.detail.busy;
        if (stockBusy) { stockResult.hidden = true; stockResult.textContent = ""; }
        edit.hidden = stockBusy || !edit.hasAttribute("href");
        updateControls();
    });
    window.addEventListener("stockflow:stock-refresh", event => {
        if (event.detail?.message) {
            stockResult.textContent = event.detail.message;
            stockResult.dataset.tone = event.detail.success ? "success" : "error";
            stockResult.hidden = false;
        }
        loadProduct();
    });
    loadProduct();
})();
