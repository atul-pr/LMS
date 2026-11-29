# In-Memory Caching and Rate Limiting in Multi-Instance Deployments

TrueDue uses **in-process** Caffeine caches (`CacheConfig`, `LoanProductService`) and **in-process** Bucket4j token buckets (`InMemoryRateLimiterService`, `RateLimitingFilter`) by design for a single-node deployment. Running several JVM instances behind a load balancer introduces two important limits:

1. **Stale reads and split cache invalidation (`Caffeine`)**
   - `@CacheEvict` only clears entries inside the instance that handled `PATCH /api/loan-products/{id}/rates`. Sibling instances continue serving old product rates until their local TTL (`truedue.cache.product-ttl`, default `10m`) expires.
   - Each JVM also maintains its own warm-up and hit ratio independently.
   - **Production upgrade path:** Replace `CaffeineCacheManager` with a shared Redis `RedisCacheManager` (or publish an invalidation broadcast over Redis Pub/Sub / outbox) when strict cross-node freshness is required.

2. **Per-node multiplied rate limits (`Bucket4j` in-memory)**
   - Each instance stores independent token buckets per IP/user, so with $N$ instances behind round-robin balancing a caller effectively receives up to $N \times \text{capacity}$ requests before hitting `429 Too Many Requests`.
   - **Production upgrade path:** Switch `InMemoryRateLimiterService` to Bucket4j's `ProxyManager` backed by Redis (`bucket4j-redis` / Lettuce) or enforce global edge limits at an API gateway so token consumption is atomic across all replicas.
