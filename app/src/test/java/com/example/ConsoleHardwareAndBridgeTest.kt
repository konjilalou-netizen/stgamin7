package com.example

import com.example.core.model.ConsolePlatform
import com.example.core.model.GamingStation
import com.example.hardware.Base64Compat
import com.example.hardware.ChiakiButtons
import com.example.hardware.ChiakiControllerState
import com.example.hardware.ChiakiNativeBridge
import com.example.hardware.ChiakiTouchPoint
import com.example.hardware.ChiakiTouchpadSpec
import com.example.hardware.ConsolePowerState
import com.example.hardware.DefaultConsoleStreamEngine
import com.example.hardware.NativeStreamState
import com.example.hardware.PairingKeyStorage
import com.example.hardware.PairingKeyVault
import com.example.hardware.PlayStationDdpParser
import com.example.hardware.PsnAccountIdCodec
import com.example.hardware.ScreenStreamKind
import com.example.hardware.StoredPairingCredentials
import com.example.hardware.XboxXHomeClient
import com.example.hardware.normalizedAxisToShort
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsoleHardwareAndBridgeTest {

    private class InMemoryPairingStorage : PairingKeyStorage {
        val data = mutableMapOf<String, String>()
        override fun getString(key: String): String? = data[key]
        override fun putString(key: String, value: String) {
            data[key] = value
        }
        override fun remove(key: String) {
            data.remove(key)
        }
    }

    @Test
    fun `psn account id base64 codec decodes valid 8-byte binary id and rejects invalid inputs`() {
        val raw8 = byteArrayOf(0x01, 0x23, 0x45, 0x67, 0x89.toByte(), 0xAB.toByte(), 0xCD.toByte(), 0xEF.toByte())
        val encoded = PsnAccountIdCodec.encode8BytesToBase64(raw8)
        val decoded = PsnAccountIdCodec.decodeBase64To8Bytes(encoded)

        assertNotNull(decoded)
        assertArrayEquals(raw8, decoded)
        assertTrue(PsnAccountIdCodec.isValidBase64AccountId(encoded))

        // Invalid Base64 or wrong decoded length must fail cleanly
        assertNull(PsnAccountIdCodec.decodeBase64To8Bytes(""))
        assertNull(PsnAccountIdCodec.decodeBase64To8Bytes("not-valid-base64!!!"))
        assertNull(PsnAccountIdCodec.decodeBase64To8Bytes("AQID")) // only 3 bytes, not 8
        assertArrayEquals(raw8, Base64Compat.decode(encoded))
    }

    @Test
    fun `pairing key vault encrypts and decrypts station credentials round trip with AES-256-GCM`() {
        val memStorage = InMemoryPairingStorage()
        val testAesKey = ByteArray(32) { (it + 7).toByte() }
        val vault = PairingKeyVault(memStorage, fallbackKeyBytesForJvmTests = testAesKey)

        val original = StoredPairingCredentials(
            stationId = "station_post_1",
            psnAccountIdBase64 = "ASNFZ4mrze8=",
            registKeyHex = "a1b2c3d4e5f6",
            rpKeyHex = "00112233445566778899aabbccddeeff",
            consoleMac = "AA:BB:CC:DD:EE:FF",
            hostName = "PS5-Lounge-01"
        )

        assertTrue(vault.save(original))

        // Ensure plaintext secrets are NOT stored unencrypted
        val rawStored = memStorage.data["enc_pair_station_post_1"].orEmpty()
        assertTrue(rawStored.isNotBlank())
        assertFalse(rawStored.contains(original.rpKeyHex))
        assertFalse(rawStored.contains(original.registKeyHex))

        val loaded = vault.load("station_post_1")
        assertNotNull(loaded)
        assertEquals(original.psnAccountIdBase64, loaded?.psnAccountIdBase64)
        assertEquals(original.registKeyHex, loaded?.registKeyHex)
        assertEquals(original.rpKeyHex, loaded?.rpKeyHex)
        assertEquals(original.consoleMac, loaded?.consoleMac)

        // Ensure station isolation (POST 2 cannot read POST 1 keys)
        assertNull(vault.load("station_post_2"))

        vault.remove("station_post_1")
        assertNull(vault.load("station_post_1"))
    }

    @Test
    fun `playstation ddp parser extracts awake status, running game name, and standby status`() {
        val ps5AwakePacket = """
            HTTP/1.1 200 Ok
            host-id:C863F1A01122
            host-type:PS5
            host-name:PS5-POST-1
            host-request-port:997
            device-discovery-protocol-version:00030010
            system-version:10010000
            running-app-titleid:PPSA13393
            running-app-name:EA SPORTS FC 25
        """.trimIndent()

        val awake = PlayStationDdpParser.parseTelemetry("192.168.0.207", ps5AwakePacket, ConsolePlatform.PS5)
        assertEquals(ConsolePlatform.PS5, awake.platform)
        assertEquals(ConsolePowerState.AWAKE, awake.powerState)
        assertEquals("PS5-POST-1", awake.hostName)
        assertEquals("EA SPORTS FC 25", awake.runningAppName)
        assertEquals("PPSA13393", awake.runningAppTitleId)

        val ps4StandbyPacket = """
            HTTP/1.1 620 Server Standby
            host-id:A1B2C3D4E5F6
            host-type:PS4
            host-name:PS4-POST-2
            device-discovery-protocol-version:00020020
            system-version:11500001
        """.trimIndent()

        val standby = PlayStationDdpParser.parseTelemetry("192.168.0.158", ps4StandbyPacket, ConsolePlatform.PS4)
        assertEquals(ConsolePlatform.PS4, standby.platform)
        assertEquals(ConsolePowerState.STANDBY, standby.powerState)
        assertEquals("", standby.runningAppName)
    }

    @Test
    fun `chiaki bridge never fakes success when native library is absent and clamps controller input`() = runTest {
        assertFalse(ChiakiNativeBridge.isNativeLibraryLoaded)
        assertEquals(0, ChiakiNativeBridge.activeSessionCount())

        val regRes = ChiakiNativeBridge.registerConsole(
            hostIp = "192.168.0.207",
            platform = ConsolePlatform.PS5,
            psnAccountIdBase64 = "ASNFZ4mrze8=",
            pin8Digits = "12345678"
        )
        assertFalse(regRes.ok)

        val started = ChiakiNativeBridge.startNativeSession(
            stationId = "post_1",
            hostIp = "192.168.0.207",
            platform = ConsolePlatform.PS5,
            registKeyHex = "aabbcc",
            rpKeyHex = "00112233445566778899aabbccddeeff"
        )
        assertFalse(started)
        assertFalse(ChiakiNativeBridge.isStationStreaming("post_1"))
        assertEquals(NativeStreamState.UNAVAILABLE_NO_NDK_SO, ChiakiNativeBridge.getStationState("post_1").state)

        // Verify controller normalization, dual analog stick clamping, and touchpad bounds
        val rawState = ChiakiControllerState(
            buttons = ChiakiButtons.PS or ChiakiButtons.CROSS or ChiakiButtons.L3 or ChiakiButtons.R3 or ChiakiButtons.TOUCHPAD,
            l2State = 999,
            r2State = -20,
            leftX = normalizedAxisToShort(1.5f),
            leftY = normalizedAxisToShort(-1.5f),
            rightX = normalizedAxisToShort(0.5f),
            rightY = normalizedAxisToShort(0f),
            touch1 = ChiakiTouchPoint(active = true, id = 1, x = 5000, y = -10)
        ).normalized()

        assertEquals(255, rawState.l2State)
        assertEquals(0, rawState.r2State)
        assertEquals(32767.toShort(), rawState.leftX)
        assertEquals((-32767).toShort(), rawState.leftY)
        assertEquals(ChiakiTouchpadSpec.MAX_X, rawState.touch1.x)
        assertEquals(0, rawState.touch1.y)
    }

    @Test
    fun `xbox xhome client parses real json structures and honestly marks webrtc media unavailable`() {
        assertFalse(XboxXHomeClient.isWebRtcMediaTransportAvailable)

        val consolesJson = """
            {
              "results": [
                {
                  "serverId": "FD00112233445566",
                  "deviceName": "Xbox-Lounge-1",
                  "consoleType": "XboxSeriesX",
                  "powerState": "ConnectedStandby",
                  "outOfHomeWarning": false
                }
              ]
            }
        """.trimIndent()
        val consoles = XboxXHomeClient.parseHomeConsolesJson(consolesJson)
        assertEquals(1, consoles.size)
        assertEquals("FD00112233445566", consoles[0].serverId)
        assertEquals("XboxSeriesX", consoles[0].consoleType)

        val stateJson = """{"state": "ReadyToConnect"}"""
        val state = XboxXHomeClient.parseSessionStateJson(stateJson)
        assertEquals("ReadyToConnect", state.state)
    }

    @Test
    fun `stream engine resolves stream kinds accurately without game pass shortcuts`() {
        val engine = DefaultConsoleStreamEngine()
        assertEquals(ScreenStreamKind.NONE, engine.resolveStreamKind(""))
        assertEquals(ScreenStreamKind.RTSP_OR_HLS, engine.resolveStreamKind("rtsp://192.168.0.50:554/stream1"))
        assertEquals(ScreenStreamKind.HTTP_SNAPSHOT, engine.resolveStreamKind("http://192.168.0.50/snapshot.jpg"))
        assertEquals(ScreenStreamKind.IN_APP_WEB_STREAM, engine.resolveStreamKind("http://192.168.0.50:8889/stream"))
        assertFalse(engine.supportsEmbeddedNativeDecoder())

        val unpaired = GamingStation(id = "s1", ipAddress = "192.168.0.207")
        assertFalse(unpaired.hasPlayStationPairingKeys())
        val paired = unpaired.copy(psnCredential = "abc", rpKey = "001122")
        assertTrue(paired.hasPlayStationPairingKeys())
    }

    @Test
    fun `playstation ddp wakeup credential formats hex regist key to unsigned decimal and default controller is idle`() {
        assertEquals("439041101", PlayStationDdpParser.formatWakeupUserCredential("1a2b3c4d"))
        assertEquals("16", PlayStationDdpParser.formatWakeupUserCredential("0x00000010"))
        assertEquals("1234567890123456", PlayStationDdpParser.formatWakeupUserCredential("1234567890123456"))
        assertEquals("", PlayStationDdpParser.formatWakeupUserCredential("   "))

        val idle = ChiakiControllerState()
        assertEquals(0, idle.buttons)
        assertEquals(0, idle.l2State)
        assertEquals(0, idle.r2State)
        assertEquals(0.toShort(), idle.leftX)
        assertEquals(0.toShort(), idle.leftY)
        assertEquals(0.toShort(), idle.rightX)
        assertEquals(0.toShort(), idle.rightY)
        assertFalse(idle.touch1.active)
        assertFalse(idle.touch2.active)
    }
}
