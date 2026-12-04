(() => {
    "use strict";

    const panel = document.querySelector("#stock-change");
    const form = document.querySelector("#stock-form");
    const fields = document.querySelector("#stock-fields");
    const type = document.querySelector("#stock-type");
    const quantity = document.querySelector("#stock-quantity");
    const submit = document.querySelector("#stock-submit");
    const notice = document.querySelector("#stock-notice");
    const reload = document.querySelector("#stock-reload");
    const preview = document.querySelector("#stock-preview");
    const numbers = new Intl.NumberFormat("ko-KR");
    let productId = null;
    let currentStock = 0;
    let busy = false;
    let needsReload = false;
    let generation = 0;
    let controller = null;

    class HttpFailure extends Error {
        constructor(status) { super("Request failed"); this.status = status; }
    }

    function parsedQuantity() {
        const value = quantity.value.trim();
        if (!/^\d{1,10}$/.test(value)) return null;
        const amount = Number(value);
        return amount >= 1 && amount <= 2147483647 ? amount : null;
    }

    function updatePreview() {
        const amount = parsedQuantity();
        const next = amount === null ? null : currentStock + (type.value === "increase" ? amount : -amount);
        preview.textContent = next !== null && next >= 0 && next <= 2147483647
            ? `현재 ${numbers.format(currentStock)}개 → 처리 후 예상 ${numbers.format(next)}개`
            : `조회 시점 재고 ${numbers.format(currentStock)}개 · 처리 수량을 확인해 주세요.`;
        submit.textContent = busy ? "처리 중…" : type.value === "increase" ? "입고 처리" : "출고 처리";
    }

    function updateControls() {
        fields.disabled = busy || needsReload || !productId;
        reload.disabled = busy;
        panel.setAttribute("aria-busy", String(busy));
        updatePreview();
    }

    function processing(value) {
        busy = value;
        updateControls();
        window.dispatchEvent(new CustomEvent("stockflow:stock-processing", { detail: { busy: value } }));
    }

    function clear() {
        generation++;
        controller?.abort();
        controller = null;
        productId = null;
        currentStock = 0;
        needsReload = false;
        panel.hidden = true;
        form.reset();
        quantity.removeAttribute("aria-invalid");
        notice.textContent = "";
        notice.hidden = true;
        reload.hidden = true;
        preview.textContent = "";
        processing(false);
    }

    function showNotice(message, requireReload = false) {
        notice.textContent = message;
        notice.hidden = false;
        needsReload = requireReload;
        reload.hidden = !requireReload;
    }

    function refresh(message, success = false) {
        window.dispatchEvent(new CustomEvent("stockflow:stock-refresh", { detail: { message, success } }));
    }

    async function request(path, signal, options = {}) {
        return fetch(path, { credentials: "same-origin", cache: "no-store", signal, ...options,
            headers: { Accept: "application/json", ...options.headers } });
    }

    form.addEventListener("submit", async event => {
        event.preventDefault();
        if (busy || needsReload || !productId) return;
        notice.hidden = true;
        quantity.removeAttribute("aria-invalid");
        const amount = parsedQuantity();
        let message = null;
        if (amount === null) message = "처리 수량을 1~2,147,483,647개의 정수로 입력해 주세요.";
        else if (type.value === "decrease" && amount > currentStock) message = "현재 조회된 재고보다 많은 수량을 출고할 수 없습니다. 최신 재고는 상품을 새로고침해 확인해 주세요.";
        else if (type.value === "increase" && amount > 2147483647 - currentStock) message = "입고 후 재고가 최대 수량 2,147,483,647개를 초과합니다.";
        if (message) {
            quantity.setAttribute("aria-invalid", "true");
            showNotice(message);
            quantity.focus();
            return;
        }
        const currentGeneration = generation;
        const action = type.value;
        const label = action === "increase" ? "입고" : "출고";
        const requestController = new AbortController();
        controller = requestController;
        const timeout = setTimeout(() => requestController.abort(), 10000);
        let sent = false;
        processing(true);
        try {
            const memberResponse = await request("/api/auth/me", requestController.signal);
            if (!memberResponse.ok) throw new HttpFailure(memberResponse.status);
            const member = await memberResponse.json();
            if (currentGeneration !== generation) return;
            if (member.role !== "ADMIN") {
                refresh("관리자만 입고·출고를 처리할 수 있습니다. 계정 정보를 다시 확인했습니다.");
                return;
            }
            const tokenResponse = await request("/api/auth/csrf", requestController.signal);
            if (!tokenResponse.ok) throw new HttpFailure(tokenResponse.status);
            const token = await tokenResponse.json();
            if (currentGeneration !== generation) return;
            sent = true;
            const response = await request(`/api/products/${productId}/stock/${action}`, requestController.signal, {
                method: "POST", headers: { "Content-Type": "application/json", [token.headerName]: token.token },
                body: JSON.stringify({ quantity: amount })
            });
            if (currentGeneration !== generation) return;
            if (response.status !== 200) throw new HttpFailure(response.status);
            refresh(`${numbers.format(amount)}개 ${label} 처리를 완료했습니다. 최신 재고와 이력을 조회합니다.`, true);
        } catch (error) {
            if (currentGeneration !== generation) return;
            if (error instanceof HttpFailure && error.status === 401) {
                window.dispatchEvent(new CustomEvent("stockflow:authentication-required"));
            } else if (error instanceof HttpFailure && error.status === 404) {
                window.dispatchEvent(new CustomEvent("stockflow:product-missing"));
            } else if (error instanceof HttpFailure && error.status === 403) {
                refresh("처리 권한 또는 인증 정보가 변경되어 요청이 거절되었습니다. 계정 정보를 다시 확인했습니다.");
            } else if (error instanceof HttpFailure && error.status === 409) {
                showNotice("실제 재고가 부족해 출고하지 못했습니다. 상품을 다시 조회한 뒤 수량을 확인해 주세요.", true);
            } else if (error instanceof HttpFailure && error.status === 400) {
                showNotice("처리 수량이나 실제 재고가 허용 범위를 벗어나 처리하지 못했습니다. 상품을 다시 조회해 주세요.", true);
            } else if (sent) {
                showNotice("처리 결과를 확인하지 못했습니다. 같은 요청을 다시 보내기 전에 상품을 다시 조회하여 재고와 이력을 확인해 주세요.", true);
            } else {
                showNotice("서버에 연결하지 못했습니다. 입력 내용은 유지됩니다. 연결 상태를 확인한 뒤 다시 시도해 주세요.");
            }
        } finally {
            clearTimeout(timeout);
            if (currentGeneration === generation) { controller = null; processing(false); }
        }
    });

    window.addEventListener("stockflow:product-cleared", clear);
    window.addEventListener("stockflow:product-ready", event => {
        clear();
        const product = event.detail;
        if (product.role !== "ADMIN") return;
        if (!Number.isInteger(product.stockQuantity) || product.stockQuantity < 0 || product.stockQuantity > 2147483647) return;
        productId = product.productId;
        currentStock = product.stockQuantity;
        panel.hidden = false;
        updateControls();
    });
    type.addEventListener("change", updatePreview);
    quantity.addEventListener("input", updatePreview);
    reload.addEventListener("click", () => refresh());
})();
