# Order Service

Order Service manages buyer carts, Pay on Delivery checkout, order history and status, and buyer and seller analytics. MongoDB stores one cart per buyer and one order per seller in a checkout. The gateway supplies verified identity and role. Order Service calls [Product Service](../product-service/README.md#internal-endpoints) over HTTP through Eureka for catalog lookup and stock changes.

## Cart and checkout

- Buyers select items at `/shop/cart` and review them at `/shop/checkout`. Cart quantities persist in MongoDB. The cart displays current catalog prices and stock and flags deleted or unavailable products. Adding a line leaves stock available until checkout.
- Checkout requires a trimmed address of at least 12 characters and **Pay on Delivery** confirmation in the UI. The request sends `checkoutId`, `deliveryAddress`, and selected items with `productId`, `quantity`, and `reviewedUnitPrice`. Angular retains the selection and checkout UUID in browser history state.
- Order Service checks that the selected cart quantities, prices, and availability still match. Review conflicts return `409` with item issues when available. Product Service deducts stock in a batch and checks and decrements each product atomically.
- Checkout saves one `IN_PROCESS` order per seller with item snapshots, subtotal, delivery address, and the first timeline event. It removes purchased cart lines whose quantity and revision still match. The buyer goes to **My Orders**, which shows checkout success and a warning if cart cleanup fails.
- Resubmitting the same checkout UUID returns saved orders found for that buyer. An acknowledged bulk save rejection triggers an attempt to remove partial orders and restore stock. An uncertain result can return `503`. Automatic reconciliation remains outside the current flow.

## Order management

**My Orders** (`/shop/orders`) and **Manage Orders** (`/seller/orders`) show paginated lists with status and creation date filters. A card opens a dialog with the delivery address, saved prices and totals, and a chronological status timeline.

- Sellers can move their own orders from `IN_PROCESS` to `SHIPPED`, then `DELIVERED`.
- The buyer or assigned seller can cancel an `IN_PROCESS` order. While stock restoration is in progress, shipping is blocked. Restoration uses the order ID to avoid adding the same stock twice on a retry. The order becomes `CANCELLED` after stock restoration succeeds.
- Buyers can hide a delivered or cancelled order from their history or redo a visible one. Redo adds its quantities to the current cart if stock allows every line. The cart shows current prices. Hiding affects buyer visibility and preserves the order for the seller and analytics.

## Analytics

Both dashboards call `GET /orders/analytics` and use delivered order snapshots, including orders the buyer hid. Each ranking returns up to five entries, ranked by units with product or category ID as the tie-breaker. Order list filters apply to the list only.

| Page | Metrics |
| --- | --- |
| My Orders | Total spent, most-bought products with spending per product, and top categories by units bought. |
| Manage Orders | Revenue, units sold, and best-selling products with revenue per product. Only the signed-in seller's items contribute. |

Analytics load when the page opens. Reload after marking an order delivered to see updated figures.

## API

Call protected routes through the gateway with a Bearer token.

| Endpoint | Access and result |
| --- | --- |
| `GET /cart` | Buyer. Cart lines, availability, and total. |
| `POST /cart/items` | Buyer. Adds `{ productId, quantity }`. |
| `PATCH /cart/items/{productId}` | Buyer. Sets `{ quantity }`. |
| `DELETE /cart/items/{productId}`, `DELETE /cart` | Buyer. Removes a line or clears the cart. |
| `POST /orders/checkout` | Buyer. Returns `201` with saved orders, combined total, and `cartCleanupFailed`. |
| `GET /orders` | Buyer or seller. Supports `page`, `size`, `status`, `createdFrom` (inclusive), and `createdBefore` (exclusive). |
| `GET /orders/{orderId}` | Order owner. Returns order details and timeline. |
| `PATCH /orders/status` | Order owner with permission for the transition. Takes `{ orderId, status }`. |
| `DELETE /orders/{orderId}`, `POST /orders/{orderId}/redo` | Buyer. Hides or redoes an eligible order. |
| `GET /orders/analytics` | Buyer or seller. Returns the signed-in account's metrics. |

## Run and verify

Follow the [local infrastructure setup](../../README.md#run-application-services-locally). Set `ORDER_SERVICE_PORT` (default `6205`), `MONGO_ORDER_DATABASE` (default `order_db`), and the MongoDB and Eureka settings in root `.env.local`.

```bash
cd backend/order-service
./mvnw spring-boot:run
```

Run `./mvnw test` in this directory or `make verify` from the repository root. For a manual check, place one checkout with items from two sellers, deliver one seller's order, and confirm that only that portion counts on both relevant dashboards.
