package com.example.service

/**
 * Pure-Kotlin RFC-1035 IPv4/UDP DNS packet parser and local NXDOMAIN response builder.
 *
 * Used by LocalDnsVpnService to inspect DNS queries locally on-device with zero remote logging.
 * Note: A local DNS VPN filters domain resolution only; it cannot and does not decrypt HTTPS bodies.
 */
object DnsPacketFilter {

    private const val IP_PROTOCOL_UDP = 17
    private const val DNS_PORT = 53

    data class ParsedDnsPacket(
        val ipHeaderLength: Int,
        val srcIp: ByteArray,
        val dstIp: ByteArray,
        val srcPort: Int,
        val dstPort: Int,
        val dnsPayloadOffset: Int,
        val dnsPayloadLength: Int,
        val transactionId: Int,
        val queryDomain: String
    )

    fun parseIpv4UdpDnsQuery(packet: ByteArray, length: Int): ParsedDnsPacket? {
        if (length < 28) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null

        val ipHeaderLength = (packet[0].toInt() and 0x0F) * 4
        if (ipHeaderLength < 20 || length < ipHeaderLength + 8 + 12) return null

        val protocol = packet[9].toInt() and 0xFF
        if (protocol != IP_PROTOCOL_UDP) return null

        val udpOffset = ipHeaderLength
        val srcPort = readUInt16(packet, udpOffset)
        val dstPort = readUInt16(packet, udpOffset + 2)
        if (dstPort != DNS_PORT) return null

        val udpLength = readUInt16(packet, udpOffset + 4)
        val dnsOffset = udpOffset + 8
        val dnsLength = (udpLength - 8).coerceAtMost(length - dnsOffset)
        if (dnsLength < 12) return null

        val flags = readUInt16(packet, dnsOffset + 2)
        val isResponse = (flags and 0x8000) != 0
        if (isResponse) return null

        val qdCount = readUInt16(packet, dnsOffset + 4)
        if (qdCount < 1) return null

        val domain = extractQName(packet, dnsOffset, dnsOffset + 12, dnsOffset + dnsLength)
            ?: return null

        return ParsedDnsPacket(
            ipHeaderLength = ipHeaderLength,
            srcIp = packet.copyOfRange(12, 16),
            dstIp = packet.copyOfRange(16, 20),
            srcPort = srcPort,
            dstPort = dstPort,
            dnsPayloadOffset = dnsOffset,
            dnsPayloadLength = dnsLength,
            transactionId = readUInt16(packet, dnsOffset),
            queryDomain = domain
        )
    }

    /**
     * Builds a valid IPv4 + UDP + DNS NXDOMAIN (RCODE=3) response packet to immediately block
     * the queried domain locally on the device.
     */
    fun buildNxDomainResponsePacket(
        originalPacket: ByteArray,
        parsed: ParsedDnsPacket
    ): ByteArray {
        val dnsPayload = originalPacket.copyOfRange(
            parsed.dnsPayloadOffset,
            parsed.dnsPayloadOffset + parsed.dnsPayloadLength
        )
        // Set QR=1 (response), RD preserved, RA=1, RCODE=3 (NXDOMAIN)
        val rdBit = dnsPayload[2].toInt() and 0x01
        dnsPayload[2] = (0x81 or rdBit).toByte()
        dnsPayload[3] = 0x83.toByte()
        // Zero ANCOUNT, NSCOUNT, ARCOUNT
        dnsPayload[6] = 0; dnsPayload[7] = 0
        dnsPayload[8] = 0; dnsPayload[9] = 0
        dnsPayload[10] = 0; dnsPayload[11] = 0

        return wrapDnsResponseInIpv4Udp(parsed, dnsPayload)
    }

    fun wrapDnsResponseInIpv4Udp(
        parsed: ParsedDnsPacket,
        dnsResponsePayload: ByteArray
    ): ByteArray {
        val ipHeaderLen = 20
        val udpHeaderLen = 8
        val totalLen = ipHeaderLen + udpHeaderLen + dnsResponsePayload.size
        val out = ByteArray(totalLen)

        // IPv4 Header
        out[0] = 0x45.toByte() // Version 4, IHL 5 (20 bytes)
        out[1] = 0x00
        writeUInt16(out, 2, totalLen)
        writeUInt16(out, 4, parsed.transactionId)
        out[6] = 0x40.toByte() // Don't fragment
        out[7] = 0x00
        out[8] = 64.toByte() // TTL
        out[9] = IP_PROTOCOL_UDP.toByte()
        // Swap src and dst IP
        System.arraycopy(parsed.dstIp, 0, out, 12, 4)
        System.arraycopy(parsed.srcIp, 0, out, 16, 4)
        val ipChecksum = computeIpv4Checksum(out, 0, ipHeaderLen)
        writeUInt16(out, 10, ipChecksum)

        // UDP Header (swap src and dst port; checksum 0 valid for IPv4 UDP)
        writeUInt16(out, ipHeaderLen, parsed.dstPort)
        writeUInt16(out, ipHeaderLen + 2, parsed.srcPort)
        writeUInt16(out, ipHeaderLen + 4, udpHeaderLen + dnsResponsePayload.size)
        writeUInt16(out, ipHeaderLen + 6, 0)

        // DNS Payload
        System.arraycopy(dnsResponsePayload, 0, out, ipHeaderLen + udpHeaderLen, dnsResponsePayload.size)
        return out
    }

    fun extractQName(
        buffer: ByteArray,
        dnsStart: Int,
        startOffset: Int,
        limit: Int
    ): String? {
        val labels = mutableListOf<String>()
        var pos = startOffset
        var guard = 0
        while (pos < limit && guard++ < 64) {
            val len = buffer[pos].toInt() and 0xFF
            if (len == 0) break
            // Pointer compression (0xC0)
            if ((len and 0xC0) == 0xC0) {
                if (pos + 1 >= limit) return null
                val ptr = ((len and 0x3F) shl 8) or (buffer[pos + 1].toInt() and 0xFF)
                pos = dnsStart + ptr
                continue
            }
            pos++
            if (pos + len > limit) return null
            labels.add(String(buffer, pos, len, Charsets.US_ASCII))
            pos += len
        }
        return if (labels.isEmpty()) null else labels.joinToString(".").lowercase()
    }

    private fun readUInt16(buf: ByteArray, offset: Int): Int {
        return ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)
    }

    private fun writeUInt16(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 1] = (value and 0xFF).toByte()
    }

    private fun computeIpv4Checksum(buf: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        while (i < offset + length) {
            val word = ((buf[i].toInt() and 0xFF) shl 8) or (buf[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFFL) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFFL).toInt()
    }
}
