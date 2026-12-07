package com.cosmasbio.mark1.shadow

import android.content.pm.ApplicationInfo
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.BuildConfig
import com.cosmasbio.mark1.analyzer.IvdAnalyzerRepository
import com.cosmasbio.mark1.analyzer.SpotCenter
import com.cosmasbio.mark1.analyzer.SpotMeasurement
import com.cosmasbio.mark1.analyzer.SamplingRadii
import com.cosmasbio.mark1.analyzer.LaneMeasurement
import com.cosmasbio.mark1.analyzer.PhotometryResult
import com.cosmasbio.mark1.data.reading.LocalReadingStore
import com.cosmasbio.mark1.data.reading.ProtectedReadingStore
import com.cosmasbio.mark1.data.reading.ReadingRun
import com.cosmasbio.mark1.data.input.ReaderInput
import com.cosmasbio.mark1.data.input.ReaderInputStore
import com.cosmasbio.mark1.data.integrity.IntegrityHasher
import com.cosmasbio.mark1.data.local.Mark1Database
import com.cosmasbio.mark1.model.reading.ReadingResultV1
import com.cosmasbio.mark1.model.reading.ScreeningBand
import java.io.File
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class ReadingShadowTest {
    private val device = InstrumentationRegistry.getInstrumentation()
    private val ctx = device.targetContext
    private fun asset(name: String) = device.context.assets.open(name).use { it.readBytes() }
    private val result = ReadingResultV1.decode(asset("result.json").decodeToString())
    private val text = asset("explain.json").decodeToString()
    private val b = Binding(result.captureId,1,IntegrityHasher.sha256(asset("source.png").inputStream()),
        result.cartridge,result.policyVersion,result.modelVersion)
    private val source = Source(b,true,true,true,true,false,3,1)
    private val rules = Rules(mapOf(
        "L1" to LanePolicy("THC",.71,.10,.45,ScreeningBand.NEGATIVE,"T_SPOT_RETAINED"),
        "L2" to LanePolicy("FYL",.31,.10,.45,ScreeningBand.POSITIVE,"T_SPOT_REDUCED")
    ),"CONFIRM_REQUEST",setOf("CONTROL_OK","COMPETITIVE_T_DROP"),"test-20x20",20,20,"확인 검사를 요청합니다.")
    private val keys = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
    private val dir = File(ctx.cacheDir,UUID.randomUUID().toString()).apply { mkdirs() }
    private var calls = 0
    @After fun clean() { dir.deleteRecursively() }

    // Signed fixture payloads exercise loading and verification; no language-model runtime is substituted in the APK.
    private fun <I,T> signed(role: String, bytes: ByteArray, execute: (ByteArray,I)->T): SignedRunner<I,T> {
        val file = File(dir,"$role.data").apply { writeBytes(bytes) }
        val sha = IntegrityHasher.sha256(bytes.inputStream())
        val descriptor = listOf("dfree.shadow/1",role,b.model,b.policy,b.cartridge.panelId,b.cartridge.calibrationVersion,sha)
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(keys.private)
        signer.update(descriptor.joinToString("\n").encodeToByteArray())
        val sig = File(dir,"$role.sig").apply { writeBytes(signer.sign()) }
        return SignedRunner(file,sig,keys.public,sha,32) { data,input -> calls++; execute(data,input) }
    }
    private fun head() = signed<Source,BoundHead>("head",asset("result.json")) { data,input ->
        BoundHead(input.binding,ReadingResultV1.decode(data.decodeToString()))
    }
    private fun slm() = signed<ReadingResultV1,BoundExplanation>("explanation",asset("explain.json")) { data,input ->
        check(input.imageSha256 == b.imageHash)
        BoundExplanation(b,data.decodeToString())
    }

    @Test fun sourceInvalidQcAndRevisionsPrecedeGeneration() {
        val h = head()
        val s = slm()
        for (bad in listOf(source.copy(qrVerified=false),source.copy(withinExpiry=false),source.copy(uniqueKit=false))) {
            assertEquals(ShadowDecision(Tier.PENDING,Reason.SOURCE),ReadingShadow.evaluate(bad,rules,h,s) { Long.MAX_VALUE })
        }
        assertEquals(ShadowDecision(Tier.PENDING,Reason.QC),ReadingShadow.evaluate(source.copy(invalidQc=true),rules,h,s) { 0 })
        assertEquals(0,calls)
        val stale = signed<Source,BoundHead>("head",asset("result.json")) { _,_ -> BoundHead(b.copy(revision=2),result) }
        assertEquals(ShadowDecision(Tier.PENDING,Reason.SOURCE),ReadingShadow.evaluate(source,rules,stale,s) { Long.MAX_VALUE })
        val staleText = signed<ReadingResultV1,BoundExplanation>("explanation",asset("explain.json")) { _,_ ->
            BoundExplanation(b.copy(revision=3),text)
        }
        assertEquals(ShadowDecision(Tier.B,Reason.SOURCE),ReadingShadow.evaluate(source,rules,h,staleText) { Long.MAX_VALUE })
    }

    @Test fun signedPackagesTierTransitionsAndResourceBudgets() {
        val h = head()
        val s = slm()
        fun run() = ReadingShadow.evaluate(source,rules,h,s) { Long.MAX_VALUE }
        assertEquals(ShadowDecision(Tier.A,Reason.ACCEPTED,rules.expandedTemplate),run())
        assertEquals(2,calls)
        assertEquals(ShadowDecision(Tier.C,Reason.MEMORY),ReadingShadow.evaluate(source,rules,h,s) { 16 })
        var checks = 0
        assertEquals(ShadowDecision(Tier.B,Reason.MEMORY),ReadingShadow.evaluate(source,rules,h,s) {
            if (++checks == 1) Long.MAX_VALUE else 0
        })
        s.signature.writeBytes(byteArrayOf(1,2,3))
        assertEquals(ShadowDecision(Tier.B,Reason.SIGNATURE),run())
        s.file.delete()
        assertEquals(ShadowDecision(Tier.B,Reason.MISSING),run())
        h.file.appendText("changed")
        val before = calls
        assertEquals(ShadowDecision(Tier.C,Reason.SIGNATURE),run())
        assertEquals(before,calls)
        h.file.delete()
        assertEquals(ShadowDecision(Tier.C,Reason.MISSING),run())
        val oom = signed<ReadingResultV1,BoundExplanation>("explanation",asset("explain.json")) { _,_ -> throw OutOfMemoryError("fixture") }
        assertEquals(ShadowDecision(Tier.B,Reason.MEMORY),ReadingShadow.evaluate(source,rules,head(),oom) { Long.MAX_VALUE })
    }

    @Test fun frozenOpticalGraphRunsFromSignedBytesInTheTestProcess() {
        val bytes = asset("head10/synthetic-head.tflite")
        val expectedSha = org.json.JSONObject(asset("head10/golden.json").decodeToString()).getString("model_sha256")
        assertEquals(expectedSha,IntegrityHasher.sha256(bytes.inputStream()))
        fun buffer(size: Int) = java.nio.ByteBuffer.allocateDirect(size).order(java.nio.ByteOrder.nativeOrder())
        val runner = signed<Unit,FloatArray>("head",bytes) { verified,_ ->
            val model = buffer(verified.size).apply { put(verified); rewind() }
            org.tensorflow.lite.InterpreterApi.create(model,
                org.tensorflow.lite.InterpreterApi.Options().setUseXNNPACK(false).setNumThreads(1)).use { runtime ->
                val tensors = Array<Any>(runtime.inputTensorCount) { i ->
                    val tensor = runtime.getInputTensor(i)
                    buffer(tensor.numBytes()).apply {
                        if (tensor.shape().toList()==listOf(2,2)) {
                            putFloat(.25f); putFloat(1f); putFloat(.7f); putFloat(1f)
                        } else repeat(tensor.numBytes()/4) { putFloat(.5f) }
                        rewind()
                    }
                }
                val output = buffer(8*4)
                runtime.runForMultipleInputsOutputs(tensors,mapOf(0 to output))
                output.rewind()
                FloatArray(8) { output.float }
            }
        }
        // Python CPU reference, fixed visual input 0.5. These are optical transport values only.
        val expected = floatArrayOf(.051263876f,.051263876f,.051263876f,1.0830782e-8f,
            .43079233f,.43079233f,.44609159f,4.1786974e-9f)
        assertArrayEquals(expected,runner.load("head",b,Long.MAX_VALUE,Unit),1e-5f)
        runner.file.appendText("changed")
        try { runner.load("head",b,Long.MAX_VALUE,Unit); fail("Expected digest rejection") }
        catch (e: Reject) { assertEquals(Reason.SIGNATURE,e.reason) }
        assertEquals(1,calls)
    }

    @Test fun headAgreementAndEvidenceUseIndependentRules() {
        val lanes = result.lanes
        fun check(lane: ReadingResultV1.Lane) = ExplanationVerifier.checkHead(b,rules,result.copy(lanes=listOf(lanes[0],lane)))
        assertNull(ExplanationVerifier.checkHead(b,rules,result))
        assertEquals(Reason.QC,check(lanes[1].copy(qcCodes=listOf("INV-C1"),band=ScreeningBand.POSITIVE)))
        assertEquals(Reason.AGREEMENT,check(lanes[1].copy(tc=ReadingResultV1.Quantiles(.30,.40,.42))))
        assertEquals(Reason.AGREEMENT,check(lanes[1].copy(tc=ReadingResultV1.Quantiles(.24,.31,.45))))
        assertEquals(Reason.AGREEMENT,check(lanes[1].copy(tc=ReadingResultV1.Quantiles(.50,.31,.35))))
        val boxes = result.evidence.spots + ("S.L1.C" to listOf(19,1,3,3))
        assertEquals(Reason.REFERENCE,ExplanationVerifier.checkHead(b,rules,result.copy(evidence=result.evidence.copy(spots=boxes))))
        assertEquals(Reason.SOURCE,ExplanationVerifier.checkHead(b,rules,result.copy(imageSha256="0".repeat(64))))
    }

    @Test fun codeOnlyExplanationRejectsNumbersClaimsAndOtherLaneReferences() {
        fun check(candidate: String) = ExplanationVerifier.checkText(rules,result,candidate)
        assertNull(check(text))
        assertEquals(Reason.SCHEMA,check(text.replace("\"schema\":","\"schema\":\"old\",\"schema\":")))
        assertEquals(Reason.REFERENCE,check(text.replace("\"T_SPOT_REDUCED\"","4.8")))
        assertEquals(Reason.REFERENCE,check(text.replace("H.L2.band","H.L1.band")))
        assertEquals(Reason.REFERENCE,check(text.replace("S.L1.C","S.L2.C")))
        assertEquals(Reason.SCHEMA,check(text.replace("\"validity\":","\"new_field\":\"text\",\"validity\":")))
        assertEquals(Reason.POLICY,check(text.replace("T_SPOT_REDUCED","4.8 ng/mL")))
        assertEquals(Reason.POLICY,check(text.replace("CONFIRM_REQUEST","CONFIRMED_DIAGNOSIS")))
        assertEquals(Reason.POLICY,ExplanationVerifier.checkText(rules.copy(expandedTemplate="4.8 ng/mL"),result,text))
        val bad = signed<ReadingResultV1,BoundExplanation>("explanation",text.encodeToByteArray()) { _,_ ->
            BoundExplanation(b,text.replace("S.L2.T","S.L1.T"))
        }
        assertEquals(ShadowDecision(Tier.B,Reason.REFERENCE),ReadingShadow.evaluate(source,rules,head(),bad) { Long.MAX_VALUE })
    }

    @Test fun gemmaGeneratesInShadowProcess() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("gemmaPhone") == "1")
        assertEquals("com.cosmasbio.mark1.shadow", ctx.packageName)
        assertEquals(ctx.applicationInfo.uid, android.os.Process.myUid())
        val modelDir = GemmaShadowEngine.modelDirectory(ctx)
        check(modelDir.isDirectory || modelDir.mkdirs())
        for ((name, digest) in GemmaShadowEngine.modelDigests) {
            val target = File(modelDir, name)
            if (target.isFile && IntegrityHasher.sha256(target) == digest) continue
            val tmp = File.createTempFile("import-", ".gguf", modelDir)
            try {
                // The shell supplies only the fixed benchmark weights. Inference uses app-private files.
                val fd = device.uiAutomation.executeShellCommand("cat /data/local/tmp/mark1-gemma11/$name")
                android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { input ->
                    tmp.outputStream().use { input.copyTo(it, 256 * 1024) }
                }
                assertEquals(name, digest, IntegrityHasher.sha256(tmp))
                android.system.Os.rename(tmp.absolutePath, target.absolutePath)
            } finally {
                tmp.delete()
            }
        }

        val oracle = rules.copy(action = "NONE", rationales = setOf("CONTROL_OK"),
            expandedTemplate = "추가 안내가 없습니다.", lanes = rules.lanes.mapValues { (lane, value) ->
                value.copy(note = if (lane == "L1") "T_SPOT_REDUCED" else "T_SPOT_RETAINED")
            })
        for (id in listOf("D0190", "D0198")) {
            val prefix = "gemma-first-read/$id"
            val views = (0..4).map { i ->
                device.context.assets.open("$prefix/$i.png").use { requireNotNull(android.graphics.BitmapFactory.decodeStream(it)) }
            }
            val instruction = asset("$prefix/prompt.txt").decodeToString()
            val start = android.os.SystemClock.elapsedRealtime()
            val raw = try {
                GemmaShadowEngine.generate(ctx, views, instruction)
            } finally {
                views.forEach { it.recycle() }
            }
            val elapsed = android.os.SystemClock.elapsedRealtime() - start
            val reason = ExplanationVerifier.checkText(oracle, result, raw) ?: Reason.ACCEPTED
            device.sendStatus(2, android.os.Bundle().apply {
                putString("gemmaCase", id)
                putString("gemmaRaw64", android.util.Base64.encodeToString(raw.encodeToByteArray(), android.util.Base64.NO_WRAP))
                putString("gemmaVerdict", reason.name)
                putLong("elapsedMs", elapsed)
                putInt("appPid", android.os.Process.myPid())
                putInt("appUid", android.os.Process.myUid())
            })
            assertEquals(id, if (id == "D0190") Reason.ACCEPTED else Reason.POLICY, reason)
        }
    }

    @Test fun scoreGeneratedExplanationContracts() {
        val args = InstrumentationRegistry.getArguments()
        val payload = args.getString("explainCases")
        val policy = when (args.getString("explainPolicy")) {
            null -> rules
            "synthetic-control-only-v1" -> rules.copy(action = "NONE", rationales = setOf("CONTROL_OK"),
                expandedTemplate = "추가 안내가 없습니다.")
            else -> error("Unknown explanation test policy")
        }
        org.junit.Assume.assumeTrue("Supply full-contract generations for replay", payload != null)
        val bytes = android.util.Base64.decode(requireNotNull(payload), android.util.Base64.DEFAULT)
        val cases = org.json.JSONArray(bytes.decodeToString())
        assertTrue(cases.length() > 0)
        for (index in 0 until cases.length()) {
            val item = cases.getJSONObject(index)
            val expected = item.getJSONObject("target")
            val oracle = policy.copy(lanes = policy.lanes.mapValues { (id, lane) ->
                lane.copy(note = expected.getString(id))
            })
            // Check the text verifier with the same fixture metadata and expected notes as the candidate.
            val control = org.json.JSONObject(text)
            control.put("action", policy.action)
            control.put("rationale_codes", org.json.JSONArray(policy.rationales.toList()))
            val lanes = control.getJSONArray("lanes")
            for (i in 0 until lanes.length()) {
                val lane = lanes.getJSONObject(i)
                lane.put("note_code", expected.getString(lane.getString("lane")))
            }
            assertNull(ExplanationVerifier.checkText(oracle, result, control.toString()))
            lanes.getJSONObject(0).put("band_ref", "unknown")
            assertEquals(Reason.REFERENCE, ExplanationVerifier.checkText(oracle, result, control.toString()))
            val reason = ExplanationVerifier.checkText(oracle, result, item.getString("raw"))
            device.sendStatus(2, android.os.Bundle().apply {
                putString("contractScore", item.getString("id") + "=" + (reason ?: Reason.ACCEPTED).name)
            })
        }
    }

    @Test fun partialCandidateOutputsFallBackToTemplate() {
        // Replay raw host generations against the fixture policy, without packaging model data in the APK.
        val argument = InstrumentationRegistry.getArguments().getString("vlmCandidateOutputs")
        org.junit.Assume.assumeTrue("Supply base64-encoded JSON strings for replay", argument != null)
        val bytes = android.util.Base64.decode(requireNotNull(argument), android.util.Base64.DEFAULT)
        val outputs = org.json.JSONArray(bytes.decodeToString())
        assertTrue(outputs.length() > 0)
        val h = head()
        for (i in 0 until outputs.length()) {
            val raw = outputs.getString(i).encodeToByteArray()
            val s = signed<ReadingResultV1,BoundExplanation>("explanation", raw) { data,_ ->
                BoundExplanation(b, data.decodeToString())
            }
            val decision = ReadingShadow.evaluate(source,rules,h,s) { Long.MAX_VALUE }
            assertEquals("Output index $i", Tier.B, decision.tier)
            assertTrue("Output index $i: ${decision.reason}", decision.reason in setOf(Reason.SCHEMA, Reason.REFERENCE))
        }
    }

    @Test fun receiptBindingAndPolicyUseTheSameSavedRevision() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ctx,Mark1Database::class.java).build()
        try {
            val input = ReaderInput(b.captureId,"fixture",byteArrayOf(),b.imageHash,"PNG",20,20,asset("source.png").size,1L,
                "TEST","PENDING_SERVER","UNVERIFIED_CROP",null,null,"MARK1")
            db.readerInputDao().insert(input)
            val spot = SpotMeasurement(SpotCenter(4,4),1.0,10,.5,.01,0)
            val lanes = rules.lanes.map { (id,rule) -> LaneMeasurement(id,rule.analyte,spot,spot,rule.opticalRatio,emptySet()) }
            val measured = PhotometryResult.Measured(b.captureId,b.imageHash,3,1,b.cartridge.panelId,1,
                b.cartridge.calibrationVersion,"fixture",SamplingRadii(2,4,6),lanes)
            val readings = LocalReadingStore(db,ProtectedReadingStore(ctx))
            val saved = readings.readOrMeasure(input,ReadingRun(alignment="fixture",calibration=b.cartridge.calibrationVersion)) { measured }
            val h = head()
            val s = slm()
            fun run(trusted: Source, policy: Rules = rules) =
                ReadingShadow.evaluateReceipt(saved,trusted,policy,h,s) { Long.MAX_VALUE }
            assertEquals(ShadowDecision(Tier.A,Reason.ACCEPTED,rules.expandedTemplate),run(source))
            assertEquals(Reason.SOURCE,run(source.copy(serialNumber=2)).reason)
            assertEquals(Reason.SOURCE,run(source.copy(binding=b.copy(revision=2))).reason)
            val stale = rules.lanes.getValue("L1").copy(opticalRatio=.72)
            assertEquals(Reason.AGREEMENT,run(source,rules.copy(lanes=rules.lanes+("L1" to stale))).reason)
            assertNull(readings.byRevision(input,1)?.saved?.run?.model)
            assertNull(readings.byRevision(input,2))
        } finally { db.close() }
    }

    @Test fun releaseReceiptUsesTheShadowObserverWithoutChangingTheStoredExam() = runBlocking {
        val app = ctx.applicationContext as ReadingShadowApplication
        assertTrue(app.availableModelBytes() in 0..Runtime.getRuntime().maxMemory())
        assertEquals("com.cosmasbio.mark1.shadow",ctx.packageName)
        assertFalse(BuildConfig.DEBUG || BuildConfig.OFFLINE_DEMO || BuildConfig.SKIP_LOGIN_AND_UPLOAD ||
            BuildConfig.SKIP_DEVICE_CONNECTION || BuildConfig.READER_TEST_MODE)
        assertEquals(0,ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE)
        assertTrue(ctx.assets.list("dot").isNullOrEmpty())
        assertTrue(ctx.assets.list("head10").isNullOrEmpty())
        val db = Room.inMemoryDatabaseBuilder(ctx,Mark1Database::class.java).build()
        try {
            val store = ReaderInputStore(app,db)
            val png = asset("source.png")
            val input = ReaderInput(b.captureId,"fixture",byteArrayOf(),b.imageHash,"PNG",20,20,png.size,1L,
                "IMG_TRANS_CROP","PENDING_SERVER","UNVERIFIED_CROP",null,null,"MARK1")
            db.readerInputDao().insert(input)
            val receipt = store.receipt(input,IvdAnalyzerRepository())
            assertEquals(ShadowDecision(Tier.PENDING,Reason.SOURCE),app.lastDecision)
            assertEquals(receipt.saved, store.savedRevision(input.captureId,1,null,null)?.saved)
            assertNull(receipt.saved.run.model)
            assertNull(receipt.saved.run.policy)
            assertEquals(1,db.localReadingDao().latest(input.captureId)?.revision)
        } finally { db.close() }
    }
}
