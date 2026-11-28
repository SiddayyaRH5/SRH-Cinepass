# Referral reward policy (current behaviour)

## When rewards are granted

`RewardService.qualifyReferral()` is invoked from `creditPointsForBooking()`
when a booking is confirmed and paid and meets `reward.referral.min-booking-amount`.
The referral row is locked with `SELECT FOR UPDATE`; status moves
`PENDING → QUALIFIED → REWARDED`, and a ledger entry with idempotency key
`REFERRAL:REWARD:{referralId}` credits the referrer once. Duplicate booking or
webhook processing cannot award the same referral twice because the ledger key
is unique and the referral row is locked.

## Cancellation behaviour

Referral rewards are **not reversed** on booking cancellation or refund. There
is no auditable reversal ledger entry and no verified policy defining when a
referral should be clawed back. The Phase 30D/30E accounting fixes therefore
deliberately leave these balances unchanged.

## Risk

A customer can refer another customer, the referred customer can complete a
qualifying booking, cancel it (receiving the standard 90% refund and seat-level
reward reversals), while the referrer retains the referral points. This is a
business/accounting exposure, not a technical idempotency defect.

## Required decision

Before launch, the business owner must either:

1. Accept this as policy and document it in customer terms, or
2. Define an explicit, auditable reversal rule (which bookings, what window,
   what happens if the referrer already spent the points) and authorize a
   future implementation.

No speculative reversal was implemented and no customer balances were changed.
