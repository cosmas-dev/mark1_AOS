package com.cosmasbio.mark1.data.reading

import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.data.device.Mark1DeviceManager
import com.cosmasbio.mark1.iot.GistFlutterCaptureClient
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReaderTransportTest {
    @Test fun capturesPngOverLocalReaderProtocol() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val png = inst.context.assets.open("source.png").use { it.readBytes() }
        val loopback = InetAddress.getByName("127.0.0.1")
        ServerSocket(0, 1, loopback).use { server ->
            server.soTimeout = 8000
            val peer = async(Dispatchers.IO) {
                server.accept().use { sock ->
                    sock.soTimeout = 8000
                    val input = sock.getInputStream().bufferedReader()
                    val out = sock.getOutputStream()
                    fun expect(cmd: String, value: Int) {
                        val command = JSONObject(input.readLine())
                        assertEquals("B001", command.getString("header"))
                        assertEquals(cmd, command.getJSONObject("body").getString("CMD"))
                        assertEquals(value, command.getJSONObject("body").getInt("DATA"))
                    }
                    expect("BL_CTRL", 1)
                    expect("CAM_CTRL", 1)
                    val done = """{"body":{"CMD":"CAM_CTRL","DATA":"DONE"}}""".encodeToByteArray()
                    out.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(done.size.toLong()).array())
                    out.write(done)
                    expect("IMG_TRANS_CROP", 1)
                    out.write(ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
                        .putInt(4).putInt(png.size).putInt(png.size).array())
                    out.write(png)
                    expect("BL_CTRL", 0)
                }
            }
            val manager = Mark1DeviceManager(Dispatchers.IO, InetSocketAddress(loopback, server.localPort)) { Socket() }
            try {
                val capture = GistFlutterCaptureClient(inst.targetContext, manager).captureAndSave("", "", "")
                val file = File(capture.imagePath)
                try {
                    assertArrayEquals(png, file.readBytes())
                    assertEquals(MessageDigest.getInstance("SHA-256").digest(png).joinToString("") { "%02x".format(it) },
                        capture.imageSha256)
                    peer.await()
                } finally {
                    file.delete()
                }
            } finally {
                manager.disconnect()
            }
        }
    }
}
