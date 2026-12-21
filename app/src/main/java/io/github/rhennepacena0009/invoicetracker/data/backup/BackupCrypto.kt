package io.github.rhennepacena0009.invoicetracker.data.backup

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** The password is wrong, or the encrypted part of the file was changed or damaged. */
internal class WrongPasswordException(cause: Throwable) : Exception("wrong password or damaged file", cause)

/**
 * Password protection for a backup file: a 256-bit key from PBKDF2-HMAC-SHA256 with a random salt,
 * then AES-256-GCM, which also detects any change to the encrypted bytes. Platform crypto only, no
 * extra library. The password itself is never stored; a forgotten password can't be recovered.
 */
internal object BackupCrypto {
    const val CIPHER = "AES-256-GCM"
    const val KDF = "PBKDF2-HMAC-SHA256"

    /** OWASP's 2023 recommendation for PBKDF2-HMAC-SHA256. */
    const val DEFAULT_ITERATIONS = 600_000

    /** A file asking for more is refused rather than left to run for minutes. */
    const val MAX_ITERATIONS = 5_000_000L

    const val IV_BYTES = 12
    private const val SALT_BYTES = 16
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128

    fun encrypt(
        plaintext: ByteArray,
        password: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
        random: SecureRandom = SecureRandom(),
    ): Pair<EncryptionHeader, ByteArray> {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
        return EncryptionHeader(iterations, salt, iv) to cipher.doFinal(plaintext)
    }

    /** @throws WrongPasswordException if the password is wrong or the ciphertext was altered. */
    fun decrypt(header: EncryptionHeader, ciphertext: ByteArray, password: CharArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(password, header.salt, header.iterations), GCMParameterSpec(TAG_BITS, header.iv))
        return try {
            cipher.doFinal(ciphertext)
        } catch (e: AEADBadTagException) {
            throw WrongPasswordException(e)
        } catch (e: GeneralSecurityException) {
            // Too short to hold the tag, for example: a damaged file, which reads the same to the user.
            throw WrongPasswordException(e)
        }
    }

    private fun key(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
