package app.tvtools

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.cleanyour.adb.wire.AdbPublicKeyCodec
import tv.cleanyour.adb.wire.AdbSignature
import tv.cleanyour.adb.wire.AdbSigner
import tv.cleanyour.adb.wire.AdbSocket
import tv.cleanyour.adb.wire.AuthToken
import tv.cleanyour.adb.wire.KeyBacking
import tv.cleanyour.adb.wire.SocketFactory
import tv.cleanyour.core.model.AdbError
import tv.cleanyour.core.model.AdbException
import tv.cleanyour.core.model.Endpoint
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateCrtKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.RSAPublicKeySpec

/** Kunci ADB milik HP ini. Disimpan di folder privat aplikasi; TV menampilkan sidik jarinya saat meminta izin. */
class FileAdbSigner private constructor(private val file: File, pair: KeyPair) : AdbSigner {
    @Volatile private var pair: KeyPair = pair
    private val pub: RSAPublicKey get() = pair.public as RSAPublicKey

    override val publicKeyLine: String get() = AdbPublicKeyCodec.line(pub, "tvtools")
    override val fingerprint: String get() = AdbPublicKeyCodec.fingerprint(pub)
    override val backing: KeyBacking get() = KeyBacking.WRAPPED_SOFTWARE

    override suspend fun sign(token: AuthToken): ByteArray = withContext(Dispatchers.IO) {
        AdbSignature.sign(pair.private, token)
    }

    override suspend fun reset() {
        withContext(Dispatchers.IO) {
            val fresh = generate()
            save(file, fresh)
            pair = fresh
        }
    }

    companion object {
        suspend fun create(context: Context): FileAdbSigner = withContext(Dispatchers.IO) {
            val f = File(context.noBackupFilesDir, "adbkey.pk8")
            val loaded = load(f)
            val keys = loaded ?: generate().also { save(f, it) }
            FileAdbSigner(f, keys)
        }

        private fun generate(): KeyPair {
            val gen = KeyPairGenerator.getInstance("RSA")
            gen.initialize(AdbPublicKeyCodec.KEY_BITS)
            return gen.generateKeyPair()
        }

        private fun save(f: File, p: KeyPair) {
            f.parentFile?.mkdirs()
            f.writeBytes(p.private.encoded)
        }

        private fun load(f: File): KeyPair? {
            if (!f.isFile) return null
            return try {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(f.readBytes())) as RSAPrivateCrtKey
                val pub = kf.generatePublic(RSAPublicKeySpec(priv.modulus, priv.publicExponent))
                KeyPair(pub, priv)
            } catch (e: Exception) {
                null
            }
        }
    }
}

/** Soket TCP biasa ke port ADB TV (tanpa TLS). */
class TcpSocketFactory : SocketFactory {
    override suspend fun connect(endpoint: Endpoint, timeoutMs: Long): AdbSocket = withContext(Dispatchers.IO) {
        if (endpoint !is Endpoint.PlainTcp) throw AdbException(AdbError.Transport.Protocol("hanya koneksi TCP biasa yang didukung"))
        val socket = Socket()
        try {
            socket.tcpNoDelay = true
            socket.keepAlive = true
            socket.connect(InetSocketAddress(endpoint.host, endpoint.port), timeoutMs.toInt())
            TcpSocket(socket)
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
    }
}

private class TcpSocket(private val socket: Socket) : AdbSocket {
    private val input = socket.getInputStream()
    private val output = socket.getOutputStream()

    override suspend fun read(buf: ByteArray, off: Int, len: Int): Int = withContext(Dispatchers.IO) {
        try {
            input.read(buf, off, len)
        } catch (e: IOException) {
            if (socket.isClosed) -1 else throw e
        }
    }

    override suspend fun write(buf: ByteArray, off: Int, len: Int) = withContext(Dispatchers.IO) { output.write(buf, off, len) }

    override suspend fun flush() = withContext(Dispatchers.IO) { output.flush() }

    override fun close() {
        try {
            socket.close()
        } catch (e: IOException) {
        } catch (e: CancellationException) {
            throw e
        }
    }
}

/** Pesan kesalahan yang mudah dipahami. */
fun describe(e: AdbError): String = when (e) {
    AdbError.Transport.Unreachable -> "TV tidak terjangkau. Pastikan HP dan TV satu Wi-Fi dan IP-nya benar."
    AdbError.Transport.Refused -> "Koneksi ditolak. Aktifkan ADB debugging / network debugging (port 5555) di TV."
    is AdbError.Transport.Timeout -> "Waktu habis saat menghubungi TV."
    AdbError.Transport.Closed -> "Koneksi ke TV terputus."
    AdbError.Transport.NoShellV2 -> "TV ini terlalu lama dan tidak mendukung shell v2."
    AdbError.Auth.Denied -> "Ditolak di TV. Pilih Izinkan pada dialog di layar TV."
    AdbError.Auth.PendingTooLong -> "Dialog izin di TV tidak dijawab tepat waktu. Coba hubungkan lagi."
    AdbError.Device.NotEnoughSpace -> "Penyimpanan TV penuh."
    else -> e.toString()
}

fun describe(t: Throwable): String = if (t is AdbException) describe(t.error) else (t.message ?: t.javaClass.simpleName)
