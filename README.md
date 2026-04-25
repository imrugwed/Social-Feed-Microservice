# Social Feed Microservice

Spring Boot microservice acting as an API gateway and guardrail system for a social feed platform. Uses PostgreSQL as the source of truth and Redis for real-time atomic guardrails, virality scoring, and notification batching.

---

## Tech Stack

- Java 17
- Spring Boot 3.x
- PostgreSQL (via Docker)
- Redis (via Docker, Spring Data Redis)
- Lombok

---

## Running Locally

### 1. Start infrastructure

```bash
docker-compose up -d
```

This spins up:
- PostgreSQL on port `5410` → mapped internally to `5432`
- Redis on port `6379`

### 2. Run the application

```bash
./mvnw spring-boot:run
```

The app starts on `http://localhost:8080`. Hibernate will auto-create the schema on first run (`ddl-auto: update`).

### 3. Import the Postman collection

Import `SocialFeed_API.postman_collection.json` into Postman. Set the `base_url` variable to `http://localhost:8080` and `post_id` to a valid post ID after creating one.

---

## API Endpoints

| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | `/api/posts` | Create a new post |
| POST | `/api/posts/{postId}/comments` | Add a comment (User or Bot) |
| POST | `/api/posts/{postId}/like` | Like a post |

---

## Project Structure

```
com.app.social
├── entity          → JPA entities: User, Bot, Post, Comment
├── repository      → Spring Data JPA repositories
├── service         → PostService, CommentService, LikeService,
│                     ViralityService, NotificationService
├── guardrail       → GuardrailService (Redis atomic caps)
├── controller      → PostController (REST layer)
├── scheduler       → NotificationSweeper (@Scheduled CRON)
├── config          → RedisConfig
├── enums           → InteractionType
└── exception       → GlobalExceptionHandler
```

---

## Phase 2 — Thread Safety for Atomic Locks

This is the core of the assignment. Three guardrails gate every bot comment request, all enforced in Redis before any database write occurs.

### The problem with naive increment-then-check

The obvious approach — `INCR` the counter, then check if it exceeded 100, then `DECR` if it did — has a race condition. Under 200 concurrent requests, multiple threads can all call `INCR`, all receive values between 98 and 103, and all pass the check before any of them have a chance to decrement. The result is more than 100 bot comments in the database.

### The fix — Lua script for atomic check-and-cap

Redis executes Lua scripts atomically. The entire check-and-increment happens in a single round-trip with no interleaving possible:

```lua
local c = redis.call('INCR', KEYS[1])
if c > tonumber(ARGV[1]) then
  redis.call('DECR', KEYS[1])
  return -1
end
return c
```

If the script returns `-1`, the cap is exceeded and the request is rejected with HTTP `429 Too Many Requests`. The database write never happens. Because the script is atomic, it is impossible for two threads to both receive a count of exactly 100 — one will see 100 (allowed) and the next will see 101 (rejected and rolled back within the same atomic operation).

```java
DefaultRedisScript<Long> script = new DefaultRedisScript<>(CAP_SCRIPT, Long.class);
Long result = redisTemplate.execute(script, List.of(key), "100");
if (result != null && result == -1L) {
    throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Bot comment limit reached");
}
```

### Vertical cap (depth check)

Stateless validation — if `depthLevel > 20`, reject immediately with HTTP `400`. No Redis state needed since depth is supplied in the request body and is immutable once set.

### Cooldown cap (bot-per-human, 10 minutes)

Uses Redis `SETNX` (set-if-not-exists) with a 10-minute TTL via Spring's `setIfAbsent`:

```java
Boolean placed = redisTemplate.opsForValue()
    .setIfAbsent("cooldown:bot_" + botId + ":human_" + humanId, "1", 10, TimeUnit.MINUTES);
if (!Boolean.TRUE.equals(placed)) {
    throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Cooldown active");
}
```

`SETNX` is atomic by definition — either you place the key or you don't. There is no window between checking and setting, so two concurrent requests from the same bot targeting the same human cannot both succeed.

### Ordering guarantee

Redis guardrails always run before the PostgreSQL transaction commits. If any guardrail throws, the `@Transactional` method in `CommentService` never reaches `repository.save()`. This means Redis is the gatekeeper and the database only ever sees interactions that passed all three checks.

---

## Phase 3 — Notification Batching

When a bot interacts with a user's post:

- If the user has **no active cooldown** → log the notification immediately and set a 15-minute TTL key using `setIfAbsent` (atomic, prevents double-send under concurrency).
- If the user **has an active cooldown** → push the notification string into a Redis List (`user:{id}:pending_notifs`).

A `@Scheduled` task runs every 5 minutes, scans for all pending notification lists, pops all messages per user, logs a summarized message, and clears the list.

---

## Phase 4 — Design Decisions

**Stateless application layer** — no `HashMap`, no static variables. All counters, cooldowns, and pending notifications live exclusively in Redis.

**Redis as gatekeeper, PostgreSQL as source of truth** — the database only receives a write after Redis allows it. If the DB write fails after a Redis increment, the counter is decremented in a catch block to keep them in sync.

**Concurrency test expectation** — under 200 simultaneous bot comment requests on a single post, the Lua script guarantees exactly 100 are accepted. The 101st through 200th requests receive HTTP `429`.
