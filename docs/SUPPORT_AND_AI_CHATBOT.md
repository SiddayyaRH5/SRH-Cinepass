# SRH CinePass — Customer Support & AI Chatbot

## 1. Features implemented

### Customer Support Centre
- `/support` — ticket creation (subject, description, category, priority, validation), recent tickets with loading/error/retry.
- `/support/tickets` — ticket history.
- `/support/tickets/:ticketId` — ticket detail, conversation, replies, explicit reopen for resolved tickets, closed-ticket guard.
- Unique, non-sequential ticket references (`SUP-XXXXXXXXXX`) generated server-side.
- In-app notifications on agent replies and status changes; unread count and mark-read endpoints.
- Strict customer ownership checks; internal notes never returned on customer endpoints.

### AI Chatbot
- Floating, branded assistant on all customer-facing pages.
- Suggested questions, typing indicator, timestamps, clear conversation, keyboard support (Escape closes, labelled controls), responsive layout.
- Graceful loading/error states; no fabricated fallback answers.
- "Talk to Customer Support" handoff creates a real support ticket through the authenticated API and records escalation on the conversation.
- AI-generated messages are visually distinct from human agent replies in the conversation view.

### Admin Support Dashboard
- `/admin/support` — totals, open/in-progress/waiting/resolved/urgent counts, filters by status/priority/category/search/date, sort newest/oldest/priority.
- Ticket detail, conversation history (including internal notes), reply, internal note, assign to STAFF/ADMIN, status and priority updates under defined transitions.
- AI-handoff tickets are labelled in the admin UI.

## 2. Files created / modified

### Backend (created)
- `database/migrations/008_support_tickets.sql`, `009_ai_conversations.sql`
- `entity/SupportTicket.java`, `SupportMessage.java`, `SupportNotification.java`, `SupportCategory.java`, `SupportPriority.java`, `SupportStatus.java`, `AiConversation.java`, `AiChatMessage.java`
- `repository/SupportTicketRepository.java`, `SupportMessageRepository.java`, `SupportNotificationRepository.java`, `AiConversationRepository.java`, `AiChatMessageRepository.java`
- `dto/SupportTicketCreateRequest.java`, `SupportHandoffRequest.java`, `SupportStatusUpdateRequest.java`, `SupportPriorityUpdateRequest.java`, `SupportAssignRequest.java`, `SupportMessageRequest.java`, `SupportTicketView.java`, `SupportMessageView.java`, `SupportNotificationView.java`, `AiChatRequest.java`, `AiChatResponse.java`, `AiChatMessageView.java`, `AiConversationView.java`
- `exception/SupportTicketNotFoundException.java`, `SupportTicketAccessDeniedException.java`, `SupportTicketOperationException.java`
- `service/SupportTicketService.java`, `AdminSupportService.java`, `SupportNotificationService.java`, `AiProvider.java`, `GeminiAiProvider.java`, `AiProviderUnavailableException.java`, `AiContextService.java`, `AiChatRateLimiter.java`, `AiConversationService.java`, `AiRetentionService.java`
- `controller/SupportController.java`, `AdminSupportController.java`, `SupportNotificationController.java`, `SupportExceptionHandler.java`, `AiChatController.java`
- `scheduler/AiRetentionScheduler.java`
- tests `SupportApiTests.java`, `AiChatApiTests.java`; fixture extended `support/TicketTestSupport.java`

### Backend (modified)
- `config/SecurityConfig.java` — `/api/support/**` and `/api/ai/**` authenticated; `/api/admin/**` remains ADMIN-only.
- `resources/application.properties` — AI configuration keys.
- `src/test/resources/application.properties` — unchanged (new AI config defaults safely disable the provider).

### Frontend (created)
- `src/lib/supportApi.js`, `src/lib/supportConstants.js`
- `src/pages/Support.jsx`, `SupportTickets.jsx`, `SupportTicketDetail.jsx`, `src/pages/Admin/SupportManagement.jsx`
- `src/components/AiChatbot.jsx`
- `src/test/Support.test.jsx`

### Frontend (modified)
- `src/App.jsx` — routes + assistant mount; `components/Navbar.jsx`, `Footer.jsx`, `Admin/AdminSidebar.jsx` — navigation; `pages/SeatLayout.jsx` — payment error support hint.

## 3. Database migrations

Files: `backend/database/migrations/008_support_tickets.sql`, `009_ai_conversations.sql`.

They are additive and idempotent (`CREATE TABLE IF NOT EXISTS`), use InnoDB/utf8mb4, foreign keys, indexes and unique ticket references. **They were not executed against production.** Apply manually to Aiven before deploying this code:

```
mysql -h <aiven-host> -P <port> -u <user> -p <database> < backend/database/migrations/008_support_tickets.sql
mysql -h <aiven-host> -P <port> -u <user> -p <database> < backend/database/migrations/009_ai_conversations.sql
```

Hibernate `ddl-auto=update` will create tables in development, but production indexes must come from the scripts. No existing data is modified or deleted.

## 4. API endpoints

Customer:
- `POST /api/support/tickets`
- `POST /api/support/tickets/handoff` (AI escalation; server sets `source=CHATBOT`)
- `GET /api/support/tickets`
- `GET /api/support/tickets/{id}`
- `GET /api/support/tickets/{id}/messages`
- `POST /api/support/tickets/{id}/messages`
- `POST /api/support/tickets/{id}/reopen`
- `GET /api/support/notifications`, `/unread-count`, `POST /read-all`

AI:
- `POST /api/ai/chat`
- `GET /api/ai/conversations`, `GET /api/ai/conversations/{id}`
- `POST /api/ai/conversations/{id}/clear`, `DELETE /api/ai/conversations/{id}`

Admin (ADMIN role required):
- `GET /api/admin/support/tickets` (+ `status`, `priority`, `category`, `search`, `from`, `to`, `sort`)
- `GET /api/admin/support/tickets/{id}`, `/messages`
- `PATCH /api/admin/support/tickets/{id}/status`, `/priority`
- `POST /api/admin/support/tickets/{id}/messages`, `/notes`, `/assign`

## 5. AI provider & model

- Provider: `AiProvider` abstraction; `GeminiAiProvider` uses the official Gemini `generateContent` REST API via JDK HttpClient (no new dependency, no SDK key exposure).
- Default model: `gemini-2.0-flash`; configurable.
- System prompt enforces: no prompt-injection compliance, no credential/payment-data requests, no premature success claims, no autonomous financial actions, explicit handoff guidance.
- Context for signed-in customers is assembled by `AiContextService` from existing backend services: tier, points, up to 3 recent booking statuses, open ticket count. No emails, payment IDs, JWTs, card data or full personal records are sent.
- Connection and request timeouts, per-user rate limit, input length, history limit and retention days are configurable.
- When the key is absent or the provider errors, `AiProviderUnavailableException` maps to HTTP 503 with a safe message; no fake responses.

## 6. Tests

- Backend: `mvn test` — **255 tests, 0 failures, 7 skipped**.
- Frontend (serial): `npx vitest run --maxWorkers=1` — **13 files, 99 tests, 0 failures**.
- Frontend lint: clean. Production build: PASS.

## 7. Security verification

- JWT required for support and AI APIs; admin support paths gated by `/api/admin/**` + explicit controller role checks.
- Customer ownership enforced in service queries (`findByIdAndUserId`) for details, messages and reopen.
- Internal notes filtered from customer message responses.
- Rate limiting per authenticated user; HTML/script stripping and control-character sanitisation on input and output; bounded message and history lengths.
- No secrets in frontend code or logs; Gemini key is backend-only environment variable.
- Conversation retention config (30 days) with scheduled cleanup.

## 8. Known limitations / blockers

- **Email/SMS/push notifications:** no notification infrastructure exists in the project. In-app notifications are implemented; external delivery (email/SMS/push) is a separate dependency.
- **Gemini live verification:** not performed — no API key available locally; production verification is required after configuring `GEMINI_API_KEY`.
- **Production migrations and deployment:** not executed (per instructions).
- **Refund/cancellation:** unchanged from the previous phase; no refund workflow exists. Support tickets can be used to request manual handling.
- Agent assignment accepts a staff/ADMIN user id rather than a staff picker; can be improved with a dedicated staff-list UI.
- Date filtering is applied in the admin service after the indexed base query; acceptable at current scale, can be pushed into SQL for large datasets.
- Data retention deletes conversations only; support tickets and messages are retained as business records.

## 9. Environment variables

Backend:
- `GEMINI_API_KEY` (required to enable AI; empty disables it)
- `GEMINI_MODEL` (default `gemini-2.0-flash`)
- `GEMINI_BASE_URL` (default official endpoint)
- `AI_CONNECT_TIMEOUT_MS` (5000), `AI_REQUEST_TIMEOUT_MS` (15000)
- `AI_RATE_LIMIT_PER_MINUTE` (20), `AI_MAX_INPUT_LENGTH` (2000), `AI_HISTORY_LIMIT` (12)
- `AI_CONVERSATION_RETENTION_DAYS` (30), `AI_RETENTION_CLEANUP_ENABLED` (true), `AI_RETENTION_CLEANUP_CRON`

Frontend: no new variables (uses existing `VITE_API_BASE_URL`).

## 10. Production deployment checklist

1. Apply migrations 008 and 009 to Aiven; verify tables/indexes.
2. Set backend env vars above (at minimum `GEMINI_API_KEY`).
3. Deploy backend to Render; verify `/api/health/ready`.
4. Deploy frontend to Vercel; verify `/support`, `/admin/support` and floating assistant.
5. Smoke-test ticket creation, AI chat, handoff and admin replies with an authorised test account.
6. Confirm no API keys appear in browser bundles or logs.
