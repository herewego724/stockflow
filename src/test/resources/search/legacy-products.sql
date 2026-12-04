CREATE TABLE products (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    price BIGINT NOT NULL,
    stock_quantity INTEGER NOT NULL
);
INSERT INTO products(name, price, stock_quantity) VALUES ('기존 상품', 15000, 10);
