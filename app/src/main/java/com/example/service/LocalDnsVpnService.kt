package com.example.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.example.GuardApplication
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Local on-device DNS filtering VpnService.
 *
 * Privacy & Architectural Guarantees:
 * - Routes ONLY DNS resolver IP (10.215.0.2/32) through local TUN interface.
 * - Blocks OTT streaming, adult, and piracy/FMHY domains locally with instant NXDOMAIN.
 * - Forwards allowed DNS queries directly to standard public resolver (1.1.1.1) via protect().
 * - Does NOT decrypt HTTPS traffic, does NOT inspect TLS page contents, and logs zero browsing history.
 */
class LocalDnsVpnService : VpnService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var vpnInterface: ParcelFileDescriptor? = null
    private var loopJob: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopVpnInternal()
            stopSelf()
            return START_NOT_STICKY
        }
        startVpnInternal()
        return START_STICKY
    }

    private fun startVpnInternal() {
        if (vpnInterface != null && loopJob?.isActive == true) return

        val builder = Builder()
            .setSession(getString(R.string.vpn_service_label))
            .setMtu(1500)
            .addAddress(LOCAL_VPN_ADDRESS, 32)
            .addDnsServer(LOCAL_DNS_SERVER)
            .addRoute(LOCAL_DNS_SERVER, 32)
            .setBlocking(true)

        runCatching { builder.addDisallowedApplication(packageName) }

        val fd = runCatching { builder.establish() }.getOrNull()
        if (fd == null) {
            GuardRuntimeState.update {
                it.copy(
                    localDnsVpnRunning = false,
                    lastStatusNote = "Local DNS VPN permission not granted or revoked by Android."
                )
            }
            stopSelf()
            return
        }

        vpnInterface = fd
        startForegroundNotification()
        GuardRuntimeState.update {
            it.copy(
                localDnsVpnRunning = true,
                lastStatusNote = "Local DNS filter active (blocking OTT, adult & FMHY/piracy domains locally)"
            )
        }

        val app = application as GuardApplication
        scope.launch {
            app.repository.ensureSeededAndWarmCache()
            app.preferencesRepository.updateServiceFlags(localDnsVpn = true)
        }

        loopJob = scope.launch {
            runPacketLoop(fd, app)
        }
    }

    private suspend fun runPacketLoop(fd: ParcelFileDescriptor, app: GuardApplication) {
        val input = FileInputStream(fd.fileDescriptor)
        val output = FileOutputStream(fd.fileDescriptor)
        val buffer = ByteArray(2048)

        while (scope.isActive && vpnInterface != null) {
            val readLen = runCatching { input.read(buffer) }.getOrElse { -1 }
            if (readLen <= 0) {
                if (readLen < 0) break
                continue
            }

            val parsed = DnsPacketFilter.parseIpv4UdpDnsQuery(buffer, readLen) ?: continue
            GuardRuntimeState.update { it.copy(dnsQueriesInspected = it.dnsQueriesInspected + 1) }

            val settings = runCatching { app.preferencesRepository.settingsFlow.first() }.getOrNull()
            val blockedCategory = app.repository.matchBlockedDomain(
                rawHost = parsed.queryDomain,
                blockOtt = settings?.blockOttPlatforms ?: true,
                blockPiracy = settings?.blockPiracyDirectories ?: true,
                blockUnknownStreamingHeuristics = settings?.blockUnknownStreamingHeuristics ?: true
            )

            if (blockedCategory != null) {
                val nxResponse = DnsPacketFilter.buildNxDomainResponsePacket(buffer, parsed)
                runCatching { output.write(nxResponse) }
                GuardRuntimeState.update {
                    it.copy(
                        dnsQueriesBlocked = it.dnsQueriesBlocked + 1,
                        lastStatusNote = "Local DNS blocked ${blockedCategory.name} domain"
                    )
                }
            } else {
                val upstreamResp = forwardDnsUpstream(
                    buffer.copyOfRange(parsed.dnsPayloadOffset, parsed.dnsPayloadOffset + parsed.dnsPayloadLength)
                )
                if (upstreamResp != null) {
                    val responsePacket = DnsPacketFilter.wrapDnsResponseInIpv4Udp(parsed, upstreamResp)
                    runCatching { output.write(responsePacket) }
                }
            }
        }
    }

    private fun forwardDnsUpstream(queryPayload: ByteArray): ByteArray? {
        return runCatching {
            DatagramSocket().use { socket ->
                protect(socket)
                socket.soTimeout = 2500
                val upstreamAddress = InetAddress.getByName(UPSTREAM_DNS)
                val outPacket = DatagramPacket(queryPayload, queryPayload.size, upstreamAddress, 53)
                socket.send(outPacket)

                val recvBuf = ByteArray(1500)
                val inPacket = DatagramPacket(recvBuf, recvBuf.size)
                socket.receive(inPacket)
                recvBuf.copyOf(inPacket.length)
            }
        }.getOrNull()
    }

    private fun startForegroundNotification() {
        val openIntent = PendingIntent.getActivity(
            this,
            101,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification: Notification = NotificationCompat.Builder(this, GuardApplication.CHANNEL_PROTECTION)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("AI Content Guard — Local DNS Filter")
            .setContentText("Filtering adult, OTT, and piracy domains on-device.")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .build()
        startForeground(NOTIFICATION_ID, notification)
    }

    override fun onRevoke() {
        stopVpnInternal()
        notifyVpnRevoked()
        super.onRevoke()
    }

    private fun notifyVpnRevoked() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val openIntent = PendingIntent.getActivity(
            this,
            102,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val alert = NotificationCompat.Builder(this, GuardApplication.CHANNEL_RECOVERY)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Local DNS Filter Stopped")
            .setContentText("Tap to restore local domain blocking in AI Content Guard.")
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        runCatching { nm.notify(1102, alert) }
    }

    private fun stopVpnInternal() {
        loopJob?.cancel()
        loopJob = null
        runCatching { vpnInterface?.close() }
        vpnInterface = null
        GuardRuntimeState.update { it.copy(localDnsVpnRunning = false) }
        val app = application as? GuardApplication
        app?.let {
            CoroutineScope(Dispatchers.IO).launch {
                it.preferencesRepository.updateServiceFlags(localDnsVpn = false)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    override fun onDestroy() {
        stopVpnInternal()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.service.LOCAL_DNS_START"
        const val ACTION_STOP = "com.example.service.LOCAL_DNS_STOP"
        private const val LOCAL_VPN_ADDRESS = "10.215.0.1"
        private const val LOCAL_DNS_SERVER = "10.215.0.2"
        private const val UPSTREAM_DNS = "1.1.1.1"
        private const val NOTIFICATION_ID = 2001

        fun start(context: Context) {
            val intent = Intent(context, LocalDnsVpnService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, LocalDnsVpnService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }
    }
}
