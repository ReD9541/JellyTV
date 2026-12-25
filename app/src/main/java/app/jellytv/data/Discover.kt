package app.jellytv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

data class FoundServer(val name: String, val address: String)

/**
 * Asks the home network which Jellyfin servers are there. Servers in Docker often don't answer unless
 * UDP port 7359 is published, so an empty list doesn't mean there isn't one.
 */
suspend fun findServers(): List<FoundServer> = withContext(Dispatchers.IO) {
    val found = LinkedHashMap<String, FoundServer>()
    runCatching {
        DatagramSocket().use { s ->
            s.broadcast = true
            s.soTimeout = 700
            val ask = "Who is JellyfinServer?".toByteArray()
            val buf = ByteArray(4096)
            repeat(3) {
                s.send(DatagramPacket(ask, ask.size, InetAddress.getByName("255.255.255.255"), 7359))
                val end = System.currentTimeMillis() + 900
                while (System.currentTimeMillis() < end) {
                    val p = DatagramPacket(buf, buf.size)
                    if (runCatching { s.receive(p) }.isFailure) break
                    runCatching {
                        val o = String(p.data, 0, p.length).obj()
                        // The address a server gives for itself can be one only it can reach; where the answer came from always works.
                        val said = o.optString("Address").trimEnd('/')
                        val from = p.address.hostAddress
                        val port = runCatching { java.net.URI(said).port }.getOrDefault(-1).takeIf { it > 0 } ?: 8096
                        val url = if (said.contains("://$from")) said else "http://$from:$port"
                        found[o.optString("Id", url)] = FoundServer(o.optString("Name", "Jellyfin"), url)
                    }
                }
            }
        }
    }
    found.values.toList()
}
