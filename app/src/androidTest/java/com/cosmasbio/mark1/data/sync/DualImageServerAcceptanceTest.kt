package com.cosmasbio.mark1.data.sync

import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.data.auth.ServerCredentialStore
import com.cosmasbio.mark1.data.integrity.*
import com.cosmasbio.mark1.data.local.Mark1Database
import com.cosmasbio.mark1.data.repository.ExamRepository
import com.cosmasbio.mark1.data.remote.SyncConfig
import com.cosmasbio.mark1.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assume.assumeTrue
import org.junit.Assert.*
import java.io.File
import java.util.UUID

/** Explicit opt-in synthetic server test. Never interprets test pixels as a diagnosis. */
class DualImageServerAcceptanceTest {
    @Test fun resumeActualCaptureAndReplayAcknowledgements() = runBlocking {
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("liveActualDualImage") == "true")
        val app=InstrumentationRegistry.getInstrumentation().targetContext
        val store=ServerCredentialStore(app)
        val credential=requireNotNull(store.load())
        val repo=ExamRepository(Mark1Database.getInstance(app))
        val capture=requireNotNull(repo.captureById(requireNotNull(args.getString("captureId"))))
        check(capture.ownerUserId == credential.userId)
        check(ResultPayload.decode(requireNotNull(capture.payloadCanonical)).schemaVersion == 2)
        val uploader=CaptureUploader(repo,ServerAuthSession(SyncConfig.serverUrl(app),store,credential))
        val outcome=uploader.upload(capture,credential.userId)
        val error=(outcome as? UploadOutcome.Failed)?.error
        println("ACTUAL_DUAL capture=${capture.captureId} upload=${capture.uploadId} outcome=${outcome.javaClass.simpleName} code=${(error as? ServerHttpException)?.errorCode} request=${(error as? ServerHttpException)?.requestId}")
        if(error is ServerHttpException) println("ACTUAL_DUAL error=${error.serverMessage}")
        if(error is ServerContractException) println("ACTUAL_DUAL contract=${error.message}")
        assertEquals(UploadOutcome.Completed,outcome)
        val replay=requireNotNull(repo.captureById(capture.captureId)).copy(metaSynced=false,imageSynced=false,resultImageSynced=false,analysisSynced=false)
        assertEquals(UploadOutcome.Completed,uploader.upload(replay,credential.userId))
        val saved=requireNotNull(repo.captureById(capture.captureId))
        assertEquals(capture.uploadId,saved.uploadId)
        assertEquals(capture.resultSerial,saved.resultSerial)
        ResultImageProcessor.verifiedFile(saved.localImagePath,saved.imageSha256)
        ResultImageProcessor.verifiedFile(saved.resultImagePath,saved.resultSha256)
        println("ACTUAL_DUAL replay=COMPLETE sourceRetained=true resultRetained=true")
    }

    @Test fun syntheticRendererBundleAndIdempotentRetry() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveDualImage") == "true")
        val app=InstrumentationRegistry.getInstrumentation().targetContext
        val store=ServerCredentialStore(app)
        val credential=requireNotNull(store.load())
        val id=UUID.randomUUID().toString()
        val root=File(app.filesDir,"dual-image-acceptance/$id").apply { mkdirs() }
        val ctx=object:ContextWrapper(app) {
            override fun getFilesDir()=root
            override fun getNoBackupFilesDir()=File(root,"issuer").apply { mkdirs() }
        }
        val db=Room.inMemoryDatabaseBuilder(app,Mark1Database::class.java).build()
        try {
            val source=File(root,"original.png")
            val bitmap=Bitmap.createBitmap(270,410,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
            source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) };bitmap.recycle()
            val repo=ExamRepository(db)
            repo.saveExam(PersonInfo(),CaptureResult(imagePath=source.path,captureId=id,
                imageSha256=IntegrityHasher.sha256(source),capturedAtMillis=System.currentTimeMillis(),type="Synthetic QA",info="No clinical interpretation"),
                AnalysisReport(imageWidth=270,imageHeight=410,roiX=0,roiY=0,roiW=270,roiH=410,
                    channelName="GRAY",rawJson="{\"synthetic\":true}"),"SYNTHETIC-QA",credential.userId)
            val capture=ResultImageProcessor(ctx,db).prepare(id)
            val uploader=CaptureUploader(repo,ServerAuthSession(SyncConfig.serverUrl(app),store,credential))
            val outcome=uploader.upload(capture,credential.userId)
            val error=(outcome as? UploadOutcome.Failed)?.error
            println("DUAL_QA capture=$id upload=${capture.uploadId} outcome=${outcome.javaClass.simpleName} code=${(error as? ServerHttpException)?.errorCode} request=${(error as? ServerHttpException)?.requestId}")
            if (error is ServerHttpException) println("DUAL_QA serverMessage=${error.serverMessage}")
            if (error is ServerContractException) println("DUAL_QA contract=${error.message}")
            assertEquals(UploadOutcome.Completed,outcome)
            // Replay persisted request strings, as a restarted app does after lost acknowledgements.
            val replay=requireNotNull(repo.captureById(id)).copy(metaSynced=false,imageSynced=false,resultImageSynced=false,analysisSynced=false)
            assertEquals(UploadOutcome.Completed,uploader.upload(replay,credential.userId))
            assertTrue(source.isFile)
            assertEquals(capture.uploadId,repo.captureById(id)!!.uploadId)
        } finally { db.close() }
    }
}
