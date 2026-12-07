package com.cosmasbio.mark1.analyzer

import android.content.Context
import com.cosmasbio.mark1.data.integrity.IntegrityHasher
import com.cosmasbio.mark1.data.local.Mark1Database
import com.cosmasbio.mark1.model.CaptureResult
import com.cosmasbio.mark1.model.TestDraft
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Creates a new demo capture from a seeded synthetic image, without modifying the source. */
internal suspend fun captureDemoDots(context: Context, draft: TestDraft): CaptureResult? =
    withContext(Dispatchers.IO) {
        val dao = Mark1Database.getInstance(context).captureDao()
        val folder = File(context.filesDir, "captures")
        val stored = DotStoredCaptureSource(dao, folder)
        val source = dao.demoDotImagePaths().shuffled().firstNotNullOfOrNull { path ->
            stored.open(path, DotReferenceFrame::matches)
        } ?: return@withContext null

        val calls = try {
            DotPresenceAnalyzer.analyze(context.assets, source.bitmap)
        } finally {
            source.bitmap.recycle()
        }
        val captureId = UUID.randomUUID().toString()
        val target = File(folder, "$captureId.png")
        File(source.path).copyTo(target)
        CaptureResult(
            imagePath = target.path,
            name = draft.name,
            type = draft.type,
            info = "Synthetic 4-spot demo (not for diagnosis)",
            analysis = DotDatasetSeeder.report(target.path, null, null, calls),
            captureId = captureId,
            imageSha256 = IntegrityHasher.sha256(target),
            capturedAtMillis = System.currentTimeMillis(),
        )
    }
