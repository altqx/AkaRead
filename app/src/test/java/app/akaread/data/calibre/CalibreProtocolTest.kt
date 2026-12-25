package app.akaread.data.calibre

import app.akaread.data.backup.BackupConst
import app.akaread.data.metadata.COMIC_INFO_FILE
import app.akaread.data.preference.PreferenceKeys
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class CalibreProtocolTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun wireCodecRoundTripsMultiByteUtf8AndRejectsOversizedFrames() {
        val original =
            CalibreMessage(
                opcode = CalibreOpcode.SEND_BOOK,
                payload =
                    buildJsonObject {
                        put("title", JsonPrimitive("葬送のフリーレン Vol. 01"))
                        put("length", JsonPrimitive(4096))
                    },
            )
        val encoded = CalibreWireCodec.encode(original)
        val decoded = CalibreWireCodec.readMessage(ByteArrayInputStream(encoded))
        assertEquals(CalibreOpcode.SEND_BOOK, decoded.opcode)
        assertEquals("葬送のフリーレン Vol. 01", decoded.payload["title"]?.jsonPrimitive?.content)

        val oversized = "${CalibreWireCodec.MAX_CONTROL_FRAME_BYTES + 1}[0,{}]".toByteArray(Charsets.US_ASCII)
        try {
            CalibreWireCodec.readMessage(ByteArrayInputStream(oversized))
            fail("Expected IOException for oversized frame")
        } catch (_: IOException) {
        }
    }

    @Test
    fun sha1PasswordHashWithChallengeAndBroadcastReplyParsing() {
        assertEquals("", CalibreWireCodec.sha1PasswordHash("secret", ""))
        assertEquals(
            "a9993e364706816aba3e25717850c26c9cd0d89d",
            CalibreWireCodec.sha1PasswordHash("ab", "c"),
        )

        val discovered =
            CalibreDiscoveredServer.parseBroadcastReply(
                "calibre wireless device client (on workstation);8080,9090",
                "192.168.1.42",
            )
        assertNotNull(discovered)
        assertEquals("workstation", discovered!!.displayName)
        assertEquals("192.168.1.42", discovered.host)
        assertEquals(9090, discovered.wirelessPort)
        assertEquals(8080, discovered.contentServerPort)
        assertNull(CalibreDiscoveredServer.parseBroadcastReply("unrelated udp payload", "192.168.1.42"))
    }

    @Test
    fun pathSanitizerEnforcesConfinementAndExtensionAllowlist() {
        val root = tempFolder.newFolder("local")
        val valid =
            CalibrePathSanitizer.resolveTarget(
                localSourceRoot = root,
                rawLpath = "Frieren/Vol 01.cbz",
                seriesMetadata = "Sousou no Frieren",
                titleMetadata = "Vol 01",
            )
        assertNotNull(valid)
        assertTrue(valid!!.targetFile.canonicalPath.startsWith(root.canonicalPath + File.separator))
        assertEquals("Sousou no Frieren/Vol 01.cbz", valid.relativePath)

        assertNull(CalibrePathSanitizer.resolveTarget(root, "../escape.cbz"))
        assertNull(CalibrePathSanitizer.resolveTarget(root, "Series/../../escape.cbz"))
        assertNull(CalibrePathSanitizer.resolveTarget(root, "/etc/passwd.cbz"))
        assertNull(CalibrePathSanitizer.resolveTarget(root, "C:\\Windows\\book.cbz"))
        assertNull(CalibrePathSanitizer.resolveTarget(root, "Series/bad\u0000name.cbz"))
        assertNull(CalibrePathSanitizer.resolveTarget(root, "Series/.hidden.cbz"))
        assertNull(CalibrePathSanitizer.resolveTarget(root, "Series/payload.apk"))
        assertNull(CalibrePathSanitizer.resolveTarget(root, "Series/script.sh"))
    }

    @Test
    fun wirelessSessionReceivesBookIntoLocalSourceAndBlocksRemoteDeleteByDefault() {
        val localRoot = tempFolder.newFolder("calibre_local")
        val payloadBytes = "PK\u0003\u0004fake-cbz-content-123456".toByteArray(Charsets.UTF_8)
        val challenge = "2026-12-25T10:00:00Z"
        val password = "couch-pass"
        val expectedHash = CalibreWireCodec.sha1PasswordHash(password, challenge)

        val serverSocket = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val executor = Executors.newSingleThreadExecutor()
        var receivedHash: String? = null
        var deleteResponseOpcode = -1
        var overflowResponseOpcode = -1
        var receivedBookLpath: String? = null

        val serverFuture =
            executor.submit {
                serverSocket.accept().use { peer ->
                    peer.soTimeout = 5_000
                    val input = BufferedInputStream(peer.getInputStream())
                    val output = BufferedOutputStream(peer.getOutputStream())

                    CalibreWireCodec.writeMessage(
                        output,
                        CalibreMessage(
                            CalibreOpcode.GET_INITIALIZATION_INFO,
                            buildJsonObject {
                                put("serverProtocolVersion", JsonPrimitive(1))
                                put("passwordChallenge", JsonPrimitive(challenge))
                                put("currentLibraryName", JsonPrimitive("Manga Library"))
                            },
                        ),
                    )
                    val initResp = CalibreWireCodec.readMessage(input)
                    assertEquals(CalibreOpcode.OK, initResp.opcode)
                    assertTrue(initResp.payload["versionOK"]!!.jsonPrimitive.boolean)
                    receivedHash = initResp.payload["passwordHash"]?.jsonPrimitive?.contentOrNull

                    CalibreWireCodec.writeMessage(
                        output,
                        CalibreMessage(
                            CalibreOpcode.SEND_BOOK,
                            buildJsonObject {
                                put("lpath", JsonPrimitive("Yotsuba/Vol 01.cbz"))
                                put("length", JsonPrimitive(payloadBytes.size))
                                put("wantsSendOkToSendbook", JsonPrimitive(true))
                                put(
                                    "metadata",
                                    buildJsonObject {
                                        put("series", JsonPrimitive("Yotsubato"))
                                        put("title", JsonPrimitive("Vol 01"))
                                        put("authors", buildJsonArray { add(JsonPrimitive("Kiyohiko Azuma")) })
                                    },
                                )
                            },
                        ),
                    )
                    val sendAck = CalibreWireCodec.readMessage(input)
                    assertEquals(CalibreOpcode.OK, sendAck.opcode)
                    receivedBookLpath = sendAck.payload["lpath"]?.jsonPrimitive?.contentOrNull
                    output.write(payloadBytes)
                    output.flush()

                    CalibreWireCodec.writeMessage(
                        output,
                        CalibreMessage(
                            CalibreOpcode.DELETE_BOOK,
                            buildJsonObject {
                                put("lpaths", JsonArray(listOf(JsonPrimitive(receivedBookLpath!!))))
                            },
                        ),
                    )
                    val delResp = CalibreWireCodec.readMessage(input)
                    deleteResponseOpcode = delResp.opcode

                    CalibreWireCodec.writeMessage(
                        output,
                        CalibreMessage(
                            CalibreOpcode.SEND_BOOK,
                            buildJsonObject {
                                put("lpath", JsonPrimitive("Yotsuba/Huge.cbz"))
                                put("length", JsonPrimitive(Long.MAX_VALUE))
                                put("wantsSendOkToSendbook", JsonPrimitive(true))
                            },
                        ),
                    )
                    overflowResponseOpcode = CalibreWireCodec.readMessage(input).opcode

                    CalibreWireCodec.writeMessage(
                        output,
                        CalibreMessage(
                            CalibreOpcode.NOOP,
                            buildJsonObject { put("ejecting", JsonPrimitive(true)) },
                        ),
                    )
                    CalibreWireCodec.readMessage(input)
                }
            }

        try {
            val session =
                CalibreWirelessSession(
                    localSourceRoot = localRoot,
                    password = password,
                    allowRemoteDelete = false,
                    availableSpaceBytes = { 512L * 1024L * 1024L },
                )
            Socket("127.0.0.1", serverSocket.localPort).use { clientSock ->
                session.runOnSocket(clientSock)
            }
            serverFuture.get(5, TimeUnit.SECONDS)
        } finally {
            serverSocket.close()
            executor.shutdownNow()
        }

        assertEquals(expectedHash, receivedHash)
        assertEquals("Yotsubato/Vol 01.cbz", receivedBookLpath)
        assertEquals(CalibreOpcode.ERROR, deleteResponseOpcode)
        assertEquals(CalibreOpcode.ERROR, overflowResponseOpcode)

        val savedFile = File(localRoot, "Yotsubato/Vol 01.cbz")
        assertTrue(savedFile.isFile)
        assertArrayEquals(payloadBytes, savedFile.readBytes())
        assertTrue(File(localRoot, "Yotsubato/$COMIC_INFO_FILE").isFile)
        assertFalse(BackupConst.shouldBackupAppPreference(PreferenceKeys.calibreWirelessPassword, includePrivate = false))
    }
}
