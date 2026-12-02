package com.cloudshelf.reader.core.security

import android.content.Context
import android.net.Uri
import com.cloudshelf.reader.core.rustbridge.ArtefactNativeBridge
import com.cloudshelf.reader.core.rustbridge.gen.digitalIdInfo
import com.cloudshelf.reader.data.local.DigitalIdEntity
import com.cloudshelf.reader.data.local.ProductivityDao
import com.cloudshelf.reader.domain.model.DigitalIdRecord
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages PKCS#12 (`.p12` / `.pfx`) signing identities and trusted X.509 certificates stored inside
 * CloudShelf's private `filesDir/digital_ids`. Uses the Rust `pdfcraft-engine` PKCS#12 parser when
 * available and falls back to `java.security.KeyStore("PKCS12")` for inspection.
 */
@Singleton
class DigitalIdStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ProductivityDao,
    private val bridge: ArtefactNativeBridge,
) {
    private val dir: File
        get() = File(context.filesDir, "digital_ids").apply { mkdirs() }

    fun observeDigitalIds(): Flow<List<DigitalIdRecord>> =
        dao.observeDigitalIds().map { list -> list.map { it.toDomain() } }

    suspend fun getTrustedPaths(): List<String> = withContext(Dispatchers.IO) {
        dao.getTrustedDigitalIdsOnce()
            .mapNotNull { entity ->
                val f = File(entity.pkcs12Path)
                if (f.isFile) f.absolutePath else null
            }
    }

    suspend fun importPkcs12(uri: Uri, password: String): Result<DigitalIdRecord> = withContext(Dispatchers.IO) {
        runCatching {
            val id = UUID.randomUUID().toString()
            val dest = File(dir, "$id.p12")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Cannot read selected certificate file")

            val metadata = inspectPkcs12(dest, password).getOrElse { err ->
                dest.delete()
                throw err
            }
            val entity = DigitalIdEntity(
                id = id,
                displayName = metadata.displayName,
                issuer = metadata.issuer,
                email = metadata.email,
                sha256Fingerprint = metadata.sha256Fingerprint,
                validFromEpochSec = metadata.validFromEpochSec,
                validToEpochSec = metadata.validToEpochSec,
                selfSigned = metadata.selfSigned,
                pkcs12Path = dest.absolutePath,
                isTrusted = true,
                createdAtEpochMs = System.currentTimeMillis(),
            )
            dao.upsertDigitalId(entity)
            entity.toDomain()
        }
    }

    suspend fun createSelfSignedId(
        commonName: String,
        organization: String,
        email: String,
        password: String,
    ): Result<DigitalIdRecord> = withContext(Dispatchers.IO) {
        if (!bridge.isNativeAvailable) {
            return@withContext Result.failure(
                IllegalStateException("Native cryptographic signer (libartefact.so) is required to generate PKCS#12 IDs.")
            )
        }
        val id = UUID.randomUUID().toString()
        val dest = File(dir, "$id.p12")
        val args = buildMap<String, Any?> {
            put("name", commonName.trim())
            put("password", password)
            put("path", dest.absolutePath)
            if (organization.isNotBlank()) put("organization", organization.trim())
            if (email.isNotBlank()) put("email", email.trim())
        }
        val res = bridge.tool("sign_id_create", args)
        if (res.isFailure) {
            dest.delete()
            return@withContext Result.failure(res.exceptionOrNull() ?: IllegalStateException("Failed to create Digital ID"))
        }
        inspectPkcs12(dest, password).mapCatching { info ->
            val entity = DigitalIdEntity(
                id = id,
                displayName = info.displayName,
                issuer = info.issuer,
                email = info.email,
                sha256Fingerprint = info.sha256Fingerprint,
                validFromEpochSec = info.validFromEpochSec,
                validToEpochSec = info.validToEpochSec,
                selfSigned = info.selfSigned,
                pkcs12Path = dest.absolutePath,
                isTrusted = true,
                createdAtEpochMs = System.currentTimeMillis(),
            )
            dao.upsertDigitalId(entity)
            entity.toDomain()
        }
    }

    suspend fun setTrusted(record: DigitalIdRecord, trusted: Boolean) {
        dao.upsertDigitalId(
            DigitalIdEntity(
                id = record.id,
                displayName = record.displayName,
                issuer = record.issuer,
                email = record.email,
                sha256Fingerprint = record.sha256Fingerprint,
                validFromEpochSec = record.validFromEpochSec,
                validToEpochSec = record.validToEpochSec,
                selfSigned = record.selfSigned,
                pkcs12Path = record.pkcs12Path,
                isTrusted = trusted,
                createdAtEpochMs = record.createdAtEpochMs,
            )
        )
    }

    suspend fun deleteDigitalId(record: DigitalIdRecord) = withContext(Dispatchers.IO) {
        File(record.pkcs12Path).delete()
        dao.deleteDigitalId(record.id)
    }

    suspend fun syncTrustedCertificatesWithEngine() {
        if (!bridge.isNativeAvailable) return
        val paths = getTrustedPaths()
        bridge.tool("sign_trust", mapOf("clear" to true, "paths" to paths))
    }

    fun inspectPkcs12(file: File, password: String): Result<DigitalIdRecord> = runCatching {
        if (bridge.isNativeAvailable) {
            val info = digitalIdInfo(file.absolutePath, password)
            if (info.problem != null) {
                throw IllegalArgumentException(info.problem)
            }
            return@runCatching DigitalIdRecord(
                id = "",
                displayName = info.name,
                issuer = info.issuer,
                email = info.email,
                sha256Fingerprint = info.sha256,
                validFromEpochSec = info.validFrom,
                validToEpochSec = info.validTo,
                selfSigned = info.selfSigned,
                pkcs12Path = file.absolutePath,
                isTrusted = true,
                createdAtEpochMs = System.currentTimeMillis(),
            )
        }

        val ks = KeyStore.getInstance("PKCS12")
        FileInputStream(file).use { fis ->
            ks.load(fis, password.toCharArray())
        }
        val alias = ks.aliases().toList().firstOrNull { ks.isKeyEntry(it) }
            ?: error("PKCS#12 container has no private key entry")
        val cert = ks.getCertificate(alias) as? X509Certificate
            ?: error("PKCS#12 entry does not contain an X.509 certificate")
        val sha256 = MessageDigest.getInstance("SHA-256")
            .digest(cert.encoded)
            .joinToString("") { "%02x".format(it) }
        val subject = cert.subjectX500Principal.name
        val issuer = cert.issuerX500Principal.name
        val cn = subject.split(",")
            .map { it.trim() }
            .firstOrNull { it.startsWith("CN=", ignoreCase = true) }
            ?.substringAfter("=")
            ?: subject

        DigitalIdRecord(
            id = "",
            displayName = cn,
            issuer = issuer,
            email = null,
            sha256Fingerprint = sha256,
            validFromEpochSec = cert.notBefore.time / 1000L,
            validToEpochSec = cert.notAfter.time / 1000L,
            selfSigned = subject == issuer,
            pkcs12Path = file.absolutePath,
            isTrusted = true,
            createdAtEpochMs = System.currentTimeMillis(),
        )
    }

    private fun DigitalIdEntity.toDomain() = DigitalIdRecord(
        id = id,
        displayName = displayName,
        issuer = issuer,
        email = email,
        sha256Fingerprint = sha256Fingerprint,
        validFromEpochSec = validFromEpochSec,
        validToEpochSec = validToEpochSec,
        selfSigned = selfSigned,
        pkcs12Path = pkcs12Path,
        isTrusted = isTrusted,
        createdAtEpochMs = createdAtEpochMs,
    )
}
