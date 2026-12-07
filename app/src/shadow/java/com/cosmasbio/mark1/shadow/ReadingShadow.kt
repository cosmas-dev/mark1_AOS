package com.cosmasbio.mark1.shadow

import android.app.ActivityManager
import android.app.Application
import com.cosmasbio.mark1.analyzer.PhotometryResult
import com.cosmasbio.mark1.data.input.KitInputReceipt
import com.cosmasbio.mark1.data.input.ReadingReceiptObserver
import com.cosmasbio.mark1.data.integrity.IntegrityHasher
import com.cosmasbio.mark1.model.reading.ReadingResultV1
import com.cosmasbio.mark1.model.reading.ScreeningBand
import java.io.File
import java.security.PublicKey
import java.security.Signature
import kotlinx.coroutines.CancellationException

internal enum class Tier { PENDING, C, B, A }
internal enum class Reason { SOURCE, QC, AGREEMENT, SCHEMA, REFERENCE, POLICY, MISSING, SIGNATURE, MEMORY, ENGINE, ACCEPTED }
internal data class ShadowDecision(val tier: Tier, val reason: Reason,
                                   val template: String? = if (tier == Tier.B) "저장된 판독을 확인하세요." else null)

// Resolved from the trusted acquisition and the pinned lot/policy, never from SLM text.
internal data class Binding(val captureId: String, val revision: Int, val imageHash: String,
                            val cartridge: ReadingResultV1.Cartridge, val policy: String, val model: String)
internal data class LanePolicy(val analyte: String, val opticalRatio: Double, val delta: Double,
                              val positiveBoundary: Double, val band: ScreeningBand, val note: String, val twiceBoundary: Double? = null)
internal data class Rules(val lanes: Map<String,LanePolicy>, val action: String, val rationales: Set<String>,
                          val frame: String, val width: Int, val height: Int, val expandedTemplate: String)
internal data class Source(val binding: Binding, val qrVerified: Boolean, val withinExpiry: Boolean,
                           val uniqueKit: Boolean, val l1Validated: Boolean, val invalidQc: Boolean,
                           val lotNumber: Long, val serialNumber: Long) {
    fun verified() = qrVerified && withinExpiry && uniqueKit && binding.revision >= 1 &&
        binding.captureId.isNotBlank() && binding.imageHash.matches(Regex("[0-9a-f]{64}"))
}
internal data class BoundHead(val binding: Binding, val result: ReadingResultV1)
internal data class BoundExplanation(val binding: Binding, val json: String)
internal class Reject(val reason: Reason) : Exception()

// The pinned descriptor, public key and execution reserve must be supplied by the trusted deployment.
internal class SignedRunner<I,T>(val file: File, val signature: File, val key: PublicKey, val sha256: String,
                              val reserveBytes: Long, val execute: (ByteArray,I) -> T) {
    fun load(role: String, binding: Binding, budgetBytes: Long, input: I): T {
        if (!file.isFile || !signature.isFile) throw Reject(Reason.MISSING)
        val size = file.length()
        if (reserveBytes < 0 || size !in 1..Int.MAX_VALUE.toLong() || budgetBytes < reserveBytes ||
            size > budgetBytes - reserveBytes) throw Reject(Reason.MEMORY)
        val signatureSize = signature.length()
        if (!sha256.matches(Regex("[0-9a-f]{64}")) || signatureSize !in 1..256) throw Reject(Reason.SIGNATURE)
        val descriptor = listOf("dfree.shadow/1",role,binding.model,binding.policy,binding.cartridge.panelId,
            binding.cartridge.calibrationVersion,sha256)
        if (descriptor.any { !it.matches(Regex("[A-Za-z0-9_./-]{1,128}")) }) throw Reject(Reason.SIGNATURE)
        val verifier = Signature.getInstance("SHA256withECDSA")
        val valid = try {
            verifier.initVerify(key)
            verifier.update(descriptor.joinToString("\n").toByteArray(Charsets.UTF_8))
            val sig = boundedRead(signature,signatureSize.toInt())
            verifier.verify(sig)
        } catch (_: java.security.GeneralSecurityException) { false }
        if (!valid) throw Reject(Reason.SIGNATURE)
        val bytes = boundedRead(file,size.toInt())
        if (IntegrityHasher.sha256(bytes.inputStream()) != sha256) throw Reject(Reason.SIGNATURE)
        return execute(bytes,input)
    }

    private fun boundedRead(source: File, size: Int): ByteArray = source.inputStream().use { input ->
        val data = ByteArray(size)
        java.io.DataInputStream(input).readFully(data)
        if (input.read() != -1) throw Reject(Reason.SIGNATURE)
        data
    }
}

internal object ReadingShadow {
    fun evaluateReceipt(receipt: KitInputReceipt, source: Source?, rules: Rules?,
                        head: SignedRunner<Source,BoundHead>?, slm: SignedRunner<ReadingResultV1,BoundExplanation>?,
                        availableBytes: () -> Long): ShadowDecision {
        val b = source?.binding ?: return ShadowDecision(Tier.PENDING,Reason.SOURCE)
        if (!source.verified() || b.captureId != receipt.input.captureId || b.imageHash != receipt.input.imageSha256 ||
            b.revision != receipt.saved.revision) return ShadowDecision(Tier.PENDING,Reason.SOURCE)
        val measured = receipt.photometry as? PhotometryResult.Measured ?: return ShadowDecision(Tier.PENDING,Reason.QC)
        if (measured.captureId != b.captureId || measured.sourceSha256 != b.imageHash ||
            measured.lot != source.lotNumber || measured.serial != source.serialNumber ||
            measured.panel != b.cartridge.panelId || measured.calibrationVersion != b.cartridge.calibrationVersion)
            return ShadowDecision(Tier.PENDING,Reason.SOURCE)
        if (source.invalidQc || measured.lanes.size != 2 || measured.lanes.any { it.qc.isNotEmpty() || it.tc == null })
            return ShadowDecision(Tier.PENDING,Reason.QC)
        if (rules == null || measured.lanes.map { it.lane }.toSet() != rules.lanes.keys ||
            measured.lanes.any { lane -> rules.lanes[lane.lane]?.let { it.analyte == lane.analyte && it.opticalRatio == lane.tc } != true })
            return ShadowDecision(Tier.PENDING,Reason.AGREEMENT)
        return evaluate(source,rules,head,slm,availableBytes)
    }

    // Each runner releases its model/runtime buffers before returning its immutable result.
    fun evaluate(source: Source, rules: Rules?, head: SignedRunner<Source,BoundHead>?,
                 slm: SignedRunner<ReadingResultV1,BoundExplanation>?, availableBytes: () -> Long): ShadowDecision {
        val b = source.binding
        if (!source.verified())
            return ShadowDecision(Tier.PENDING,Reason.SOURCE)
        if (source.invalidQc) return ShadowDecision(Tier.PENDING,Reason.QC)
        if (!source.l1Validated || rules == null) return ShadowDecision(Tier.PENDING,Reason.POLICY)
        var fallback = Tier.C
        try {
            val boundHead = head?.load("head",b,availableBytes(),source) ?: throw Reject(Reason.MISSING)
            if (boundHead.binding != b) return ShadowDecision(Tier.PENDING,Reason.SOURCE)
            val result = boundHead.result
            val failure = ExplanationVerifier.checkHead(b,rules,result)
            if (failure != null) return ShadowDecision(Tier.PENDING,failure)
            fallback = Tier.B
            val explanation = slm?.load("explanation",b,availableBytes(),result) ?: throw Reject(Reason.MISSING)
            if (explanation.binding != b) throw Reject(Reason.SOURCE)
            ExplanationVerifier.checkText(rules,result,explanation.json)?.let { throw Reject(it) }
            return ShadowDecision(Tier.A,Reason.ACCEPTED,rules.expandedTemplate)
        } catch (e: CancellationException) { throw e }
        catch (e: Reject) { return ShadowDecision(fallback,e.reason) }
        catch (_: OutOfMemoryError) { return ShadowDecision(fallback,Reason.MEMORY) }
        catch (_: Exception) { return ShadowDecision(fallback,Reason.ENGINE) }
    }
}

internal class ReadingShadowApplication : Application(), ReadingReceiptObserver {
    // Aggregate execution status only. Receipt data and new findings never enter the view model or uploader.
    @Volatile internal var lastDecision: ShadowDecision? = null
        private set

    override fun onLocalReceipt(receipt: KitInputReceipt) {
        // S0 currently persists PENDING_SERVER; a server provenance receipt and approved policy are outstanding.
        // Derive no trusted lot, expiry or model binding from unverified QR bytes.
        lastDecision = ReadingShadow.evaluateReceipt(receipt,null,null,null,null,::availableModelBytes)
    }

    internal fun availableModelBytes(): Long {
        val info = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java).getMemoryInfo(info)
        if (info.lowMemory) return 0
        val vm = Runtime.getRuntime()
        val heapRoom = vm.maxMemory() - (vm.totalMemory() - vm.freeMemory())
        return minOf(heapRoom,info.availMem-info.threshold).coerceAtLeast(0)
    }
}
