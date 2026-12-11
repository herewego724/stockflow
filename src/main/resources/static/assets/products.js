(() => {
    "use strict";

    const rows = document.querySelector("#product-rows");
    const table = document.querySelector("#product-table-wrap");
    const panel = document.querySelector(".inventory-panel");
    const state = document.querySelector("#list-state");
    const stateHeading = document.querySelector("#state-heading");
    const stateDescription = document.querySelector("#state-description");
    const pagination = document.querySelector("#pagination");
    const previous = document.querySelector("#previous-button");
    const next = document.querySelector("#next-button");
    const refresh = document.querySelector("#refresh-button");
    const retry = document.querySelector("#retry-button");
    const login = document.querySelector("#login-link");
    const pageSize = document.querySelector("#page-size");
    const stockFilter = document.querySelector("#stock-filter");
    const stockLabels = new Map([["ALL", "전체 상품"], ["OUT_OF_STOCK", "품절 상품"], ["LOW_STOCK", "재고 부족 상품 · 5개 이하"]]);
    const searchForm = document.querySelector("#search-form");
    const searchInput = document.querySelector("#search-query");
    const searchNotice = document.querySelector("#search-notice");
    const searchSummary = document.querySelector("#search-summary");
    const searchLimit = document.querySelector("#search-limit");
    const numbers = new Intl.NumberFormat("ko-KR");
    let member = null;
    let busy = false;
    let activePage = 0;
    let requestedPage = 0;
    let totalPages = 0;
    let loaded = false;
    let authRequired = false;
    let activeQuery = "";

    function listParams(page) {
        const params = new URLSearchParams({ page: String(page), size: pageSize.value });
        if (activeQuery) params.set("query", activeQuery);
        else if (stockFilter.value !== "ALL") params.set("stock", stockFilter.value);
        return params;
    }

    function updateContext(page) {
        window.history.replaceState(null, "", `/products.html?${listParams(page)}`);
        document.querySelector("#inventory-title").textContent = activeQuery ? "검색 결과" : stockLabels.get(stockFilter.value);
        searchSummary.textContent = activeQuery ? `“${activeQuery}” 검색 결과` : "";
        searchSummary.hidden = !activeQuery;
    }

    class HttpFailure extends Error {
        constructor(status) { super("Request failed"); this.status = status; }
    }

    async function request(path) {
        const response = await fetch(path, {
            credentials: "same-origin", cache: "no-store", headers: { Accept: "application/json" },
            signal: AbortSignal.timeout(15000)
        });
        if (!response.ok) throw new HttpFailure(response.status);
        return response;
    }

    async function fetchProducts(page) {
        const params = listParams(page);
        const path = activeQuery ? "/api/products/search" : "/api/products";
        const response = await request(`${path}?${params}`);
        // Preserve Java long values before formatting prices and identifiers.
        const data = JSON.parse(await response.text(), (key, value, context) => {
            if (["id", "price", "totalElements"].includes(key) && typeof value === "number"
                    && !Number.isSafeInteger(value)) {
                if (!context?.source) throw new Error("Unsupported integer precision");
                return BigInt(context.source);
            }
            return value;
        });
        if (!Array.isArray(data.content) || !Number.isInteger(data.page) || data.page < 0
                || !Number.isInteger(data.totalPages) || data.totalPages < 0) {
            throw new Error("Invalid product page");
        }
        return data;
    }

    function updateControls() {
        panel.setAttribute("aria-busy", String(busy));
        refresh.disabled = busy || authRequired;
        pageSize.disabled = busy || authRequired;
        stockFilter.disabled = busy || authRequired;
        retry.disabled = busy;
        searchInput.disabled = busy || authRequired;
        document.querySelector("#search-button").disabled = busy || authRequired;
        document.querySelector("#search-reset").disabled = busy || authRequired;
        searchForm.setAttribute("aria-busy", String(busy));
        document.querySelector("#create-product-link").hidden = member?.role !== "ADMIN" || authRequired;
        previous.disabled = busy || !loaded || activePage === 0;
        next.disabled = busy || !loaded || activePage + 1 >= totalPages;
    }

    function showState(heading, description, canRetry = false) {
        rows.replaceChildren();
        table.hidden = true;
        pagination.hidden = true;
        state.hidden = false;
        stateHeading.textContent = heading;
        stateDescription.textContent = description;
        retry.hidden = !canRetry;
        login.hidden = true;
        loaded = false;
    }

    function cell(label, value, className = "") {
        const td = document.createElement("td");
        td.dataset.label = label;
        td.className = className;
        td.textContent = value;
        return td;
    }

    function render(data) {
        activePage = data.page;
        totalPages = data.totalPages;
        updateContext(data.page);
        document.querySelector("#total-products").textContent = numbers.format(data.totalElements);
        searchLimit.hidden = !activeQuery || data.totalElements <= 10000;
        if (data.content.length === 0) {
            if (activeQuery) showState("검색 결과가 없습니다.", "다른 검색어를 입력하거나 전체 상품을 확인해 주세요. 방금 등록·수정한 상품은 잠시 후 다시 조회해 주세요.", true);
            else if (stockFilter.value !== "ALL") showState("조건에 맞는 상품이 없습니다.", "재고 보기를 ‘전체 재고’로 바꾸거나 상품의 최신 재고를 확인해 주세요.");
            else showState("등록된 상품이 없습니다.", "상품이 등록되면 이곳에서 확인할 수 있어요.");
            return;
        }
        const fragment = document.createDocumentFragment();
        for (const product of data.content) {
            const tr = document.createElement("tr");
            const nameCell = cell("상품명", "");
            const nameLink = document.createElement("a");
            nameLink.className = "product-name-link";
            nameLink.href = `/product.html?id=${product.id}&${listParams(data.page)}`;
            nameLink.textContent = product.name;
            nameLink.setAttribute("aria-label", `${product.name} 상세 보기`);
            nameCell.append(nameLink);
            tr.append(nameCell, cell("상품 번호", `#${product.id}`),
                cell("판매가", `${numbers.format(product.price)}원`, "numeric"),
                cell("현재 재고", `${numbers.format(product.stockQuantity)}개`, "numeric"));
            const status = cell("상태", "");
            const badge = document.createElement("span");
            badge.className = product.stockQuantity === 0 ? "stock-badge empty" : "stock-badge";
            badge.textContent = product.stockQuantity === 0 ? "품절" : "재고 있음";
            status.append(badge);
            tr.append(status);
            fragment.append(tr);
        }
        rows.replaceChildren(fragment);
        state.hidden = true;
        table.hidden = false;
        pagination.hidden = false;
        const first = data.page * data.size + 1;
        const last = first + data.content.length - 1;
        document.querySelector("#item-range").textContent = `전체 ${numbers.format(data.totalElements)}개 중 ${numbers.format(first)}–${numbers.format(last)}개`;
        document.querySelector("#page-status").textContent = `${numbers.format(data.page + 1)} / ${numbers.format(data.totalPages)} 페이지`;
        loaded = true;
    }

    async function loadPage(page) {
        if (busy) return;
        if (activeQuery) page = Math.min(page, Math.floor(10000 / Number(pageSize.value)) - 1);
        busy = true;
        activePage = page;
        requestedPage = page;
        authRequired = false;
        updateContext(page);
        searchLimit.hidden = true;
        showState(activeQuery ? "검색 결과를 불러오는 중이에요." : "상품을 불러오는 중이에요.", "잠시만 기다려 주세요.");
        document.querySelector("#total-products").textContent = "—";
        updateControls();
        try {
            member = await (await request("/api/auth/me")).json();
            document.querySelector("#account-name").textContent = member.name;
            document.querySelector("#account-role").textContent = member.role === "ADMIN" ? "관리자" : "일반 회원";
            let data = await fetchProducts(page);
            if (page > 0 && page >= data.totalPages) {
                requestedPage = Math.max(0, data.totalPages - 1);
                data = await fetchProducts(requestedPage);
                if (data.page > 0 && data.page >= data.totalPages) throw new Error("Page changed again");
            }
            render(data);
        } catch (error) {
            if (error instanceof HttpFailure && error.status === 401) {
                member = null;
                authRequired = true;
                document.querySelector("#account-name").textContent = "내 계정";
                document.querySelector("#account-role").textContent = "";
                showState("로그인이 필요합니다.", "로그인한 뒤 상품 목록을 확인해 주세요.");
                login.hidden = false;
            } else if (error instanceof HttpFailure && error.status === 403) {
                showState("상품을 조회할 권한이 없습니다.", "계정 정보를 확인한 뒤 다시 시도해 주세요.", true);
            } else if (activeQuery && error instanceof HttpFailure && error.status === 503) {
                showState("검색 서비스를 이용할 수 없습니다.", "잠시 후 다시 시도하거나 ‘전체 상품’을 눌러 상품 목록을 확인해 주세요.", true);
            } else if (activeQuery && error instanceof HttpFailure && error.status === 400) {
                showState("검색 조건을 확인해 주세요.", "검색어를 1~100자로 입력하고 다시 검색해 주세요.");
            } else {
                showState(activeQuery ? "검색 결과를 불러오지 못했습니다." : "상품을 불러오지 못했습니다.", "서버 연결 상태를 확인하고 다시 시도해 주세요.", true);
            }
        } finally {
            busy = false;
            updateControls();
        }
    }

    previous.addEventListener("click", () => loadPage(Math.max(0, activePage - 1)));
    next.addEventListener("click", () => loadPage(activePage + 1));
    refresh.addEventListener("click", () => loadPage(activePage));
    retry.addEventListener("click", () => loadPage(requestedPage));
    pageSize.addEventListener("change", () => loadPage(0));
    stockFilter.addEventListener("change", () => {
        if (busy || authRequired) return;
        activeQuery = "";
        searchInput.value = "";
        searchInput.removeAttribute("aria-invalid");
        searchNotice.hidden = true;
        loadPage(0);
    });
    searchForm.addEventListener("submit", event => {
        event.preventDefault();
        if (busy || authRequired) return;
        const query = searchInput.value.trim();
        if (query.length > 100) {
            searchInput.setAttribute("aria-invalid", "true");
            searchNotice.textContent = "검색어는 100자 이하로 입력해 주세요.";
            searchNotice.hidden = false;
            searchInput.focus();
            return;
        }
        searchNotice.hidden = true;
        searchInput.removeAttribute("aria-invalid");
        activeQuery = query;
        stockFilter.value = "ALL";
        searchInput.value = query;
        loadPage(0);
    });
    document.querySelector("#search-reset").addEventListener("click", () => {
        if (busy || authRequired) return;
        activeQuery = "";
        stockFilter.value = "ALL";
        searchInput.value = "";
        searchInput.removeAttribute("aria-invalid");
        searchNotice.hidden = true;
        loadPage(0);
    });
    const params = new URLSearchParams(window.location.search);
    const rawPage = params.get("page") || "0";
    const initialPage = /^(0|[1-9]\d{0,9})$/.test(rawPage) && Number(rawPage) <= 2147483647 ? Number(rawPage) : 0;
    pageSize.value = ["10", "20", "50"].includes(params.get("size")) ? params.get("size") : "10";
    const query = (params.get("query") || "").trim();
    const initialStock = params.get("stock") || "ALL";
    stockFilter.value = !query && stockLabels.has(initialStock) ? initialStock : "ALL";
    searchInput.value = query;
    if (params.getAll("stock").length > 1 || !stockLabels.has(initialStock)) {
        showState("재고 조건을 확인해 주세요.", "전체 재고·품절·5개 이하 중 하나를 선택해 주세요.");
        updateControls();
    } else if (params.getAll("query").length > 1 || query.length > 100) {
        showState("검색어를 확인해 주세요.", "검색어는 하나만, 100자 이하로 입력해 주세요. 전체 상품으로 돌아갈 수도 있어요.");
        searchInput.setAttribute("aria-invalid", "true");
        updateControls();
    } else {
        activeQuery = query;
        loadPage(initialPage);
    }
})();
