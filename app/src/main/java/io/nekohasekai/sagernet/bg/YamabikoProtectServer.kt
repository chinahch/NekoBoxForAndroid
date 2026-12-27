package io.nekohasekai.sagernet.bg

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.Os
import io.nekohasekai.sagernet.ktx.Logs
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Abstract-namespace Unix domain socket server allowing the external yamabiko
 * binary (libyamabiko.so) to pass its outbound UDP socket fds for
 * VpnService.protect() without routing loops.
 */
object YamabikoProtectServer {
    private val running = AtomicBoolean(false)
    @Volatile
    private var serverSocket: LocalServerSocket? = null
    @Volatile
    var socketName: String = ""
        private set

    val isRunning: Boolean
        get() = running.get() && socketName.isNotEmpty()

    @Synchronized
    fun start(vpnService: VpnService) {
        stop()
        val abstractName = "yamabiko_protect_${Process.myPid()}_${System.nanoTime()}"
        val server = try {
            LocalServerSocket(abstractName)
        } catch (e: IOException) {
            Logs.w("YamabikoProtectServer failed to bind: ${e.message}")
            return
        }
        serverSocket = server
        // Leading '@' selects the Linux/Android abstract namespace in Go's net.DialUnix.
        socketName = "@$abstractName"
        running.set(true)
        thread(name = "yamabiko-protect", isDaemon = true) {
            try {
                while (running.get()) {
                    val client = try {
                        server.accept()
                    } catch (_: IOException) {
                        break
                    }
                    handleClient(vpnService, client)
                }
            } finally {
                runCatching { server.close() }
            }
        }
    }

    private fun handleClient(vpnService: VpnService, client: LocalSocket) {
        try {
            client.soTimeout = 2000
            val buf = ByteArray(1)
            client.inputStream.read(buf)
            val fds = client.ancillaryFileDescriptors
            var ok = false
            if (fds != null && fds.isNotEmpty()) {
                try {
                    val fd = fds[0]
                    ParcelFileDescriptor.dup(fd).use { pfd ->
                        ok = vpnService.protect(pfd.fd)
                    }
                } catch (e: Exception) {
                    Logs.w("YamabikoProtectServer protect error: ${e.message}")
                } finally {
                    for (fd in fds) {
                        runCatching { Os.close(fd) }
                    }
                }
            }
            runCatching {
                client.outputStream.write(if (ok) 0 else 1)
                client.outputStream.flush()
            }
        } catch (_: IOException) {
        } finally {
            runCatching { client.close() }
        }
    }

    @Synchronized
    fun stop() {
        running.set(false)
        socketName = ""
        serverSocket?.let { runCatching { it.close() } }
        serverSocket = null
    }
}
