package app.barq.engine

/** Token bucket shared by connections. rate <= 0 means unlimited. */
class RateLimiter(rate: Long = 0) {
    @Volatile
    var rate: Long = rate
        set(v) {
            synchronized(this) { field = v; tokens = 0.0; last = System.nanoTime() }
        }
    private var tokens = 0.0
    private var last = System.nanoTime()

    fun acquire(bytes: Int) {
        while (true) {
            val wait: Long
            synchronized(this) {
                val r = rate
                if (r <= 0) return
                val now = System.nanoTime()
                tokens = minOf(tokens + (now - last) / 1e9 * r, r.toDouble())
                last = now
                if (tokens >= bytes || tokens >= r) {
                    tokens -= bytes
                    return
                }
                wait = (((bytes - tokens) / r) * 1000).toLong().coerceIn(5, 500)
            }
            Thread.sleep(wait)
        }
    }
}
