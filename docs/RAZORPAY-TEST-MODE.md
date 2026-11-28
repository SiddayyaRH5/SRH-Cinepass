# Razorpay test-mode verification plan

No live or test-mode provider call was made during local development. The
following procedure must be completed with a dedicated Razorpay **test** key
set before enabling payments/refunds in production.

## Setup (operator, outside chat)

1. Create Razorpay test-mode key ID/secret and a test webhook secret.
2. Set them only in the deployment platform as `RAZORPAY_KEY_ID`,
   `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`. Never place them in source
   or frontend bundles.
3. Configure the Razorpay dashboard test webhook to
   `https://<backend-host>/api/payments/razorpay/webhook` for
   `payment.captured`, `order.paid`, `refund.processed`, `refund.failed`.

## Verification checklist

| Flow | Expected |
|---|---|
| Order creation | Amount equals booking total in paise, currency INR, order ID persisted uniquely |
| Payment signature | Server rejects invalid `razorpay_signature`; `verifyPayment` checks order ownership before confirming |
| Webhook signature | Raw-body HMAC verified; invalid signature rejected with 401 |
| Duplicate webhook | Same event ID is deduplicated; no second ticket or accounting change |
| Out-of-order events | Terminal states are not overwritten |
| Refund creation | `X-Refund-Idempotency` and stable `receipt` sent; repeated dispatch does not create a second provider refund |
| Timeout/retry | Ambiguous outcome goes to `MANUAL_REVIEW`; no automatic second refund |
| Reconciliation | Only verified provider status marks `PROCESSED` |
| Partial/full cancellation | 90% ceiling allocation conserved; seats released once |
| Late payment capture | Cancelled booking is not resurrected or re-booked |

Automated local tests use mocked gateways and H2 only; they prove local state
logic, **not** provider behaviour. Provider-side idempotency header support is
documented by Razorpay but must be confirmed on the merchant account in test mode.
