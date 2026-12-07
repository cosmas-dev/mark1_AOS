package com.cosmasbio.mark1.analyzer

import android.content.Context
import android.graphics.BitmapFactory
import com.cosmasbio.mark1.data.integrity.IntegrityHasher
import com.cosmasbio.mark1.data.local.Mark1Database
import com.cosmasbio.mark1.data.repository.ExamRepository
import com.cosmasbio.mark1.model.AnalysisReport
import com.cosmasbio.mark1.model.CaptureResult
import com.cosmasbio.mark1.model.PersonInfo
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 디버그 전용: 기기에 올려 둔 dot_dataset 이미지를 앱 DB(검사 기록)로 넣는다.
 *
 * - 이미지 위치: 앱 외부 files 폴더 안 dot_dataset 의 train, validation, test 폴더(PNG). adb push 로 올린다.
 * - 분석: 고정(frozen)된 4스팟 INT8 모델([DotPresenceAnalyzer])로 이미지마다 Left/Right C/T 존재 여부를 낸다.
 * - 같은 이미지는 항상 같은 captureId 를 받아서, 다시 실행해도 중복으로 쌓이지 않는다.
 * - 실제 검사·진단이 아니다. 화면 확인용 데이터다.
 */
internal object DotDatasetSeeder {
    const val FOLDER = "dot_dataset"
    private val SPLITS = listOf("train", "validation", "test")

    data class Progress(val done: Int, val total: Int, val saved: Int, val skipped: Int, val failed: Int, val message: String)

    /**
     * 이미지가 놓인 폴더. 앱 내부 files/dot_src (adb push 후 run-as cp 로 복사)를 먼저 보고,
     * 없으면 앱 외부 files/dot_dataset 을 본다.
     */
    fun sourceDir(context: Context): File {
        val internal = File(context.filesDir, "dot_src")
        return if (internal.isDirectory) internal else File(requireNotNull(context.getExternalFilesDir(null)), FOLDER)
    }

    suspend fun run(context: Context, onProgress: (Progress) -> Unit): Progress = withContext(Dispatchers.Default) {
        val app = context.applicationContext
        val files = SPLITS.flatMap { split ->
            File(sourceDir(app), split).listFiles { f -> f.extension.equals("png", true) }
                ?.sortedBy { it.name }?.map { split to it }.orEmpty()
        }
        val repo = ExamRepository(Mark1Database.getInstance(app))
        val captures = File(app.filesDir, "captures").apply { mkdirs() }
        val now = System.currentTimeMillis()
        var saved = 0
        var skipped = 0
        var failed = 0
        var last = Progress(0, files.size, 0, 0, 0, if (files.isEmpty()) "이미지가 없습니다: ${sourceDir(app)}" else "시작")
        onProgress(last)

        files.forEachIndexed { index, (split, source) ->
            val sampleId = source.nameWithoutExtension
            val captureId = UUID.nameUUIDFromBytes("$FOLDER/$split/$sampleId".toByteArray()).toString()
            try {
                val target = File(captures, "$captureId.png")
                if (repo.captureById(captureId) != null) {
                    skipped++
                } else {
                    if (!target.exists() || target.length() != source.length()) source.copyTo(target, overwrite = true)
                    val bitmap = checkNotNull(BitmapFactory.decodeFile(target.path)) { "이미지를 읽을 수 없습니다: ${source.name}" }
                    val calls = try { DotPresenceAnalyzer.analyze(app.assets, bitmap) } finally { bitmap.recycle() }
                    val analysis = report(target.path, split, sampleId, calls)
                    repo.saveExam(
                        person = PersonInfo(name = sampleId, dateOfBirth = "01/01/2000", organization = "$FOLDER/$split"),
                        capture = CaptureResult(
                            imagePath = target.path,
                            name = sampleId,
                            type = "Four-Spot Dot Test",
                            info = "Left C/T · Right C/T",
                            analysis = analysis,
                            captureId = captureId,
                            imageSha256 = IntegrityHasher.sha256(target),
                            // 목록에서 D0000 이 맨 위에 오도록 번호가 클수록 더 오래된 시각을 준다.
                            capturedAtMillis = now - index * 60_000L,
                        ),
                        analysis = analysis,
                        deviceId = "DOT-DATASET",
                        ownerUserId = null,
                    )
                    saved++
                }
            } catch (e: Exception) {
                failed++
                last = last.copy(message = "실패 ${source.name}: ${e.message}")
            }
            last = Progress(index + 1, files.size, saved, skipped, failed, last.message.takeIf { failed > 0 } ?: "진행 중")
            if ((index + 1) % 5 == 0 || index + 1 == files.size) onProgress(last)
        }
        last.copy(message = if (files.isEmpty()) last.message else "완료")
    }

    internal fun report(
        path: String,
        split: String?,
        sampleId: String?,
        calls: List<DotPresenceAnalyzer.Call>,
    ): AnalysisReport {
        val controls = calls.filter { it.spot.isControl }
        val tests = calls.filter { !it.spot.isControl }
        val json = JSONObject().apply {
            put("source", FOLDER)
            put("split", split)
            put("sample_id", sampleId)
            put("model", "dot_cnn/selected_int8.tflite")
            put("not_for_diagnosis", true)
            put("spots", JSONArray().apply {
                calls.forEach { call ->
                    put(JSONObject().apply {
                        put("spot", call.spot.label)
                        put("score", call.score)
                        put("present", call.present)
                    })
                }
            })
        }
        return AnalysisReport(
            rawJson = json.toString(),
            imagePath = path,
            imageWidth = DotPresenceAnalyzer.WIDTH,
            imageHeight = DotPresenceAnalyzer.HEIGHT,
            // 네 스팟을 모두 감싸는 영역(crop 269..486 x 245..521).
            roiX = 269, roiY = 245, roiW = 217, roiH = 276,
            channelName = "DOT_INT8",
            // C/T 점수는 모델의 존재 확률(0~1)이다. 두 줄(left/right) 중 큰 값을 넣는다.
            cSnr = controls.maxOfOrNull { it.score },
            tSnr = tests.maxOfOrNull { it.score },
            tDetected = tests.any { it.present },
            numPeaks = calls.count { it.present },
        )
    }
}
