package io.nekohasekai.sagernet.bg.proto

import android.os.SystemClock
import io.nekohasekai.sagernet.BuildConfig
import io.nekohasekai.sagernet.bg.GuardedProcessPool
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.fmt.buildConfig
import io.nekohasekai.sagernet.fmt.tsubasa.isTsubasa
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.runOnDefaultDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import libcore.Libcore
import moe.matsuri.nb4a.net.LocalResolverImpl
import moe.matsuri.nb4a.proxy.config.ConfigBean
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class TestInstance(profile: ProxyEntity, val link: String, private val timeout: Int) :
    BoxInstance(profile) {

    companion object {
        private val tsubasaSemaphore = Semaphore(2)
    }

    private fun needsTsubasaLimit(): Boolean {
        return (runCatching { profile.requireBean() }.getOrNull() as? ConfigBean)?.isTsubasa() == true
    }

    private fun tsubasaLocalPorts(): List<Int> {
        val ports = ArrayList<Int>()
        for ((chain) in config.externalIndex) {
            for ((port, entity) in chain.entries) {
                val bean = runCatching { entity.requireBean() }.getOrNull()
                if (bean is ConfigBean && bean.isTsubasa()) {
                    ports.add(port)
                }
            }
        }
        return ports
    }

    private suspend fun waitLocalPortsReady(
        ports: List<Int>,
        maxWaitMs: Long,
        fatalRef: AtomicReference<Throwable?>
    ) {
        val pending = ports.toMutableSet()
        val deadline = SystemClock.elapsedRealtime() + maxWaitMs
        while (pending.isNotEmpty()) {
            fatalRef.get()?.let { throw it }
            withContext(Dispatchers.IO) {
                val it = pending.iterator()
                while (it.hasNext()) {
                    val port = it.next()
                    val ready = runCatching {
                        Socket().use { socket ->
                            socket.connect(InetSocketAddress("127.0.0.1", port), 150)
                        }
                    }.isSuccess
                    if (ready) it.remove()
                }
            }
            if (pending.isEmpty()) return
            fatalRef.get()?.let { throw it }
            if (SystemClock.elapsedRealtime() >= deadline) {
                throw IOException("tsubasa startup timeout")
            }
            delay(50)
        }
    }

    suspend fun doTest(): Int {
        return if (needsTsubasaLimit()) {
            tsubasaSemaphore.withPermit { doTestInternal() }
        } else {
            doTestInternal()
        }
    }

    private suspend fun doTestInternal(): Int {
        return suspendCancellableCoroutine { c ->
            val fatalRef = AtomicReference<Throwable?>(null)
            val resumed = AtomicBoolean(false)
            fun resumeValue(value: Int) {
                if (resumed.compareAndSet(false, true) && c.isActive) {
                    c.resumeWith(Result.success(value))
                }
            }
            fun resumeError(error: Throwable) {
                if (resumed.compareAndSet(false, true) && c.isActive) {
                    c.resumeWith(Result.failure(error))
                }
            }
            processes = GuardedProcessPool {
                Logs.w(it)
                fatalRef.compareAndSet(null, it)
                resumeError(it)
            }
            val job = runOnDefaultDispatcher {
                var result: Int? = null
                var error: Throwable? = null
                use {
                    try {
                        init()
                        launch()
                        val tsubasaPorts = tsubasaLocalPorts()
                        if (tsubasaPorts.isNotEmpty()) {
                            waitLocalPortsReady(
                                tsubasaPorts,
                                maxOf(timeout.toLong(), 8000L),
                                fatalRef
                            )
                        } else if (processes.processCount > 0) {
                            // wait for plugin start
                            delay(500)
                        }
                        result = Libcore.urlTest(box, link, timeout)
                    } catch (e: Throwable) {
                        error = e
                    }
                }
                val failure = error ?: fatalRef.get()
                if (failure != null) {
                    resumeError(failure)
                } else {
                    resumeValue(result!!)
                }
            }
            c.invokeOnCancellation { job.cancel() }
        }
    }

    override fun buildConfig() {
        config = buildConfig(profile, true)
    }

    override suspend fun loadConfig() {
        // don't call destroyAllJsi here
        if (BuildConfig.DEBUG) Logs.d(config.config)
        box = Libcore.newSingBoxInstance(config.config, LocalResolverImpl)
    }

}
