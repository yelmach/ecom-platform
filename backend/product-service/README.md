# Product Service

## Purpose
`product-service` manages the seller catalog: create, list, update, and delete products.

## Main endpoints
- `GET /products` (keyword, category, price range, sorting, and pagination)
- `GET /products/categories`
- `GET /products/{id}`
- `GET /products/me` (seller products)
- `POST /products`
- `PUT /products/{id}`
- `DELETE /products/{id}`

## Internal endpoints

Order Service calls these endpoints on the private backend network:

| Endpoint                                          | Purpose                                                                                                                         |
| ------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------- |
| `POST /internal/products/lookup`                  | Accepts `{ "productIds": ["..."] }` and returns existing products for cart, checkout, or redo.                                  |
| `POST /internal/products/stock/deduct`            | Accepts a batch of items with `productId` and `quantity`. Checks and decrements stock per product and returns `204` on success. |
| `POST /internal/products/stock/restore`           | Restores quantities for checkout compensation and returns `204` on success.                                                     |
| `POST /internal/products/stock/restore/{orderId}` | Restores cancelled order quantities with per-product duplicate protection for the order ID. Returns `204` on success.           |

Media Service uses the ownership endpoint:

- `GET /internal/products/{productId}/ownership`, requiring `X-User-Id`
- Returns `204` for the owner, `403` for another user, `404` for a missing product, and `400` for missing or blank identity
- Reuses the same ownership check as product update/delete
- Called directly by media service on the trusted private backend network; unavailable through the gateway
- Deploy this endpoint before deploying media service's ownership-checking upload flow

## Core behavior
- Uses pagination for listing
- Enforces ownership checks on update/delete
- Physically deletes products and directly publishes `PRODUCT_DELETED` to Kafka.
  Waits for the publish attempt and returns `204` once the product is deleted.
  No outbox or pending-event storage.
- A publish failure is logged and deletion still returns `204`;
  cleanup is not queued for application-level replay. See `docs/kafka-events.md`.
- Conditional updates prevent a stale edit from recreating a deleted product.
- Successful image-list updates publish `PRODUCT_IMAGES_DETACHED` for removed
  IDs only. Reordering and additions emit nothing; publishing failures are logged
  and the successful update still returns `200`.
- Requires `mediaIds` to be empty on create
- Validates updated `mediaIds` against `GET /media/images/{productId}` in `media-service`

## Dependencies
- MongoDB
- Eureka (`discovery-service`)
- Media service (Eureka discovery)
- Kafka (`KAFKA_BOOTSTRAP_SERVERS`); creates `product.events` at startup

## Configuration
- `PRODUCT_SERVICE_PORT` (default `6202`)
- `MONGO_*`, `EUREKA_*`

## Quick run
```bash
cd backend/product-service
./mvnw spring-boot:run
```
