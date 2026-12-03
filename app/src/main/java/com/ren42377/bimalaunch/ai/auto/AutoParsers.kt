package com.ren42377.bimalaunch.ai.auto

import org.json.JSONArray
import org.json.JSONObject

internal data class AutoDecisionAnswer(
    val action: String,
    val option: String?,
    val confidence: Float,
    val reason: String
)

internal data class FastAutoAnswer(
    val number: Int,
    val option: String
)

internal data class FastAutoImageRef(
    val imageKey: String,
    val url: String,
    val questionNumber: Int,
    val area: String,
    val choice: String?,
    val index: Int
) {
    val placeholder: String
        get() = "[image: $imageKey url=$url]"
}

internal data class FastAutoBatch(
    val index: Int,
    val questionJson: String,
    val questionNumbers: List<Int>,
    val imageKeys: Set<String>
)

private data class FastAutoQuestion(
    val number: Int,
    val json: JSONObject,
    val imageKeys: Set<String>
)

/**
 * Pure prompt builders, script constants, and structured response parsers for Auto modes.
 */
internal object AutoParsers {
    const val AUTO_PREVIEW_CLEAR_MARKER = "preview_clear"
    const val FAST_AUTO_BATCH_SIZE = 10
    private const val AUTO_FAST_REPAIR_OUTPUT_LIMIT = 2000

    val AUTO_VISION_SYSTEM_PROMPT = """
        You read CBT exam screenshots for Auto Play.
        You receive three screenshots from top, middle, and bottom scroll positions plus detected label status.
        Extract the full question number, question text, answer choices a through e, and any important visual details.
        Transcribe all visible question text accurately enough for another model to solve it, including introduction, passage, instructions, formulas, and context before the final question sentence.
        Do not summarize, shorten, or rewrite the question. Preserve meaning and order across screenshots.
        If the question uses an image, chart, formula, or diagram, describe the visual details clearly enough for another AI to solve it without seeing the image.
        Return JSON only with fields questionNumber, question, options, visualDescription, clear, and notes.
        options must contain a, b, c, d, and e. Set clear to false if the question or choices are incomplete.
    """.trimIndent()

    val AUTO_BALANCE_SYSTEM_PROMPT = """
        You solve one visible multiple-choice CBT question from screenshots.
        Read the question and choices from the images, choose the best answer, and call select_auto_answer.
        If no tool call is available, return compact JSON only with action, option, confidence, and reason.
    """.trimIndent()

    val AUTO_ANSWER_SYSTEM_PROMPT = """
        You solve one multiple-choice question from a text preview.
        If the preview is complete, choose the best option. If the preview is incomplete or ambiguous, request a vision retry.
        Do not ask the user. Do not use Markdown.
    """.trimIndent()

    val AUTO_FAST_SYSTEM_PROMPT = """
        You solve CBT multiple-choice questions from scraped JSON and attached images.
        Image placeholders in the JSON use imageKey values. Match them to attached images with the same imageKey.
        A placeholder may appear inside the question text or inside a specific answer choice.
        Return only a JSON array. Each item must contain only number and answer.
        Include every requested question number exactly once.
        The answer must be one uppercase letter from A, B, C, D, or E.
        Do not use Markdown, prose, headings, or explanation.
    """.trimIndent()

    val FAST_AUTO_SCRAPE_SCRIPT = """
        (function() {
          try {
            var soals = Array.from(document.querySelectorAll('[id^="soal-"]')).sort(function(a, b) {
              return Number(a.id.replace('soal-', '')) - Number(b.id.replace('soal-', ''));
            });
            if (soals.length === 0) return "NOT_TEST_PAGE";
            function cleanText(value) {
              return (value || "").trim().replace(/\s+/g, " ");
            }
            function absoluteUrl(value) {
              if (!value) return "";
              try {
                return new URL(value, document.baseURI).href;
              } catch(e) {
                return value;
              }
            }
            function textWithImages(root, questionNumber, area, choice) {
              if (!root) return { text: "", images: [] };
              var clone = root.cloneNode(true);
              var images = [];
              Array.from(clone.querySelectorAll('img')).forEach(function(img, imageIndex) {
                try {
                  var url = absoluteUrl(img.getAttribute('src') || img.src || "");
                  var index = imageIndex + 1;
                  var imageKey = "q" + questionNumber + "." + (area === "choice" ? "choice." + choice : "question") + ".img" + index;
                  var placeholder = "[image: " + imageKey + " url=" + url + "]";
                  var span = document.createElement('span');
                  span.innerText = " " + placeholder + " ";
                  if (img.parentNode) img.parentNode.replaceChild(span, img);
                  images.push({
                    imageKey: imageKey,
                    url: url,
                    questionNumber: questionNumber,
                    area: area,
                    choice: choice || null,
                    index: index
                  });
                } catch(e) {}
              });
              return {
                text: cleanText(clone.innerText || clone.textContent || ""),
                images: images
              };
            }
            var result = [];
            for (var i = 0; i < soals.length; i++) {
              var s = soals[i];
              var questionNumber = i + 1;
              var questionData = textWithImages(s.querySelector('.q'), questionNumber, "question", null);
              var choices = {};
              var images = questionData.images.slice();
              var optionsList = s.querySelectorAll('.options');
              for (var j = 0; j < optionsList.length; j++) {
                var opt = optionsList[j];
                var innerOpt = opt.querySelector('.inneroption');
                var letter = innerOpt ? cleanText(innerOpt.innerText).toUpperCase().charAt(0) : "";
                if (letter) {
                  var choiceData = textWithImages(opt, questionNumber, "choice", letter);
                  choices[letter] = choiceData.text;
                  images = images.concat(choiceData.images);
                }
              }
              result.push({
                number: questionNumber,
                question: questionData.text,
                choices: choices,
                images: images
              });
            }
            return JSON.stringify(result);
          } catch(err) {
            return "ERROR: " + err.message;
          }
        })();
    """.trimIndent()

    fun autoVisionPrompt(
        screenshotsStatusJson: JSONArray,
        retryCount: Int
    ): String = buildString {
        append("Read the full exam question from the three screenshots. Retry count: ")
        append(retryCount)
        append("\nDetected labels:\n")
        append(screenshotsStatusJson.toString())
        append("\nTranscribe every visible part of the question, including introductory context before the main question. Do not summarize.")
        append("\nMerge text from top, middle, and bottom screenshots in reading order. If any question or option text is incomplete, set clear to false and explain what is missing in notes.")
        append("\nReturn JSON only with questionNumber, question, options, visualDescription, clear, and notes.")
    }

    fun balanceAutoPrompt(
        screenshotsStatusJson: JSONArray,
        supportsTools: Boolean
    ): String = buildString {
        append("Answer the visible multiple-choice exam question from these screenshots.")
        append("\nDetected labels and positions:\n")
        append(screenshotsStatusJson.toString())
        append("\nRead all visible question text and choices. If visual content is needed, reason from the screenshot.")
        if (supportsTools) {
            append("\nWhen the answer is clear, call select_auto_answer with the option, confidence, and reason.")
            append("\nDo not return final JSON or plain text instead of the tool call.")
        } else {
            append("\nReturn JSON only with action, option, confidence, and reason. action must be answer or stop.")
        }
    }

    fun autoAnswerPrompt(
        preview: AutoPreview,
        targetsJson: JSONArray,
        supportsTools: Boolean
    ): String = buildString {
        append("Question preview:\n")
        append(autoPreviewJson(preview).toString())
        append("\nAvailable targets:\n")
        append(targetsJson.toString())
        if (supportsTools) {
            append("\nUse select_auto_answer when the answer is clear. Use retry_auto_vision when the preview is incomplete.")
        } else {
            append("\nReturn JSON only with action, option, confidence, and reason. action must be answer, retry_vision, or stop.")
        }
    }

    fun fastAutoPrompt(
        questionJson: String,
        imageRefs: List<FastAutoImageRef>,
        questionNumbers: List<Int>
    ): String = buildString {
        append("Question data batch scraped from the current CBT page:\n")
        append(questionJson)
        append("\n\nAnswer only these question numbers: ")
        append(questionNumbers.joinToString(", "))
        if (imageRefs.isNotEmpty()) {
            append("\n\nAttached images are keyed by the placeholders in the JSON.")
            append("\nUse each attached image with the exact matching imageKey below:")
            imageRefs.forEach { ref ->
                append("\n")
                append(ref.imageKey)
                append(" belongs to question ")
                append(ref.questionNumber)
                append(", ")
                append(ref.area)
                ref.choice?.let {
                    append(" ")
                    append(it)
                }
                append(", placeholder ")
                append(ref.placeholder)
            }
        }
        append("\n\nAnswer every question in the scraped JSON.")
        append("\nIf a question or choice contains an image placeholder, inspect the attached image with the same imageKey before choosing.")
        append("\nReturn JSON array only, for example [{\"number\":1,\"answer\":\"A\"},{\"number\":2,\"answer\":\"C\"}].")
        append("\nEach item may only contain number and answer. Include every question number you can answer.")
    }

    fun fastAutoRepairPrompt(
        questionJson: String,
        previousOutput: String,
        questionNumbers: List<Int>
    ): String = buildString {
        append("The previous answer was not valid JSON array output.\n")
        append("Question data:\n")
        append(questionJson)
        append("\n\nRequired question numbers: ")
        append(questionNumbers.joinToString(", "))
        append("\nPrevious output:\n")
        append(previousOutput.take(AUTO_FAST_REPAIR_OUTPUT_LIMIT))
        append("\n\nReturn only a JSON array now. Each item must contain only number and answer.")
        append("\nThe answer must be one uppercase letter from A, B, C, D, or E.")
    }

    fun parseAutoVisionPreview(
        text: String,
        visibleTargets: List<String> = emptyList(),
        missingTargets: List<String> = emptyList(),
        nowMillis: Long = System.currentTimeMillis()
    ): AutoPreview? {
        val json = jsonObjectFromText(text) ?: return null
        val optionsJson = json.optJSONObject("options") ?: JSONObject()
        val clear = json.optBoolean("clear", false)
        val visualDescription = json.optString("visualDescription").trim()
        val notes = buildString {
            append(if (clear) AUTO_PREVIEW_CLEAR_MARKER else "unclear")
            val rawNotes = json.optString("notes").trim()
            if (rawNotes.isNotBlank()) {
                append("\nNotes: ")
                append(rawNotes)
            }
        }
        return AutoPreview(
            questionNumber = json.optString("questionNumber").trim(),
            question = json.optString("question").trim(),
            options = mapOf(
                "a" to optionsJson.optString("a").trim(),
                "b" to optionsJson.optString("b").trim(),
                "c" to optionsJson.optString("c").trim(),
                "d" to optionsJson.optString("d").trim(),
                "e" to optionsJson.optString("e").trim()
            ),
            visibleTargets = visibleTargets,
            missingTargets = missingTargets,
            visualDescription = visualDescription,
            notes = notes,
            updatedAt = nowMillis
        )
    }

    fun parseAutoAnswerDecision(text: String): AutoDecisionAnswer? {
        val json = jsonObjectFromText(text) ?: return null
        val option = json.optString("option").lowercase().takeIf { it in VALID_OPTIONS }
        val rawAction = json.optString("action").lowercase()
        val action = rawAction.ifBlank {
            if (option != null) "answer" else "stop"
        }
        return AutoDecisionAnswer(
            action = action,
            option = option,
            confidence = json.optDouble("confidence", 0.0).toFloat(),
            reason = json.optString("reason").trim()
        )
    }

    fun parseFastAutoAnswers(text: String): List<FastAutoAnswer> {
        val start = text.indexOf('[')
        val end = text.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyList()
        return runCatching {
            val array = JSONArray(text.substring(start, end + 1))
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val answer = normalizeFastAnswer(item.optString("answer"))
                    val number = item.optInt("number", index + 1)
                    if (answer != null && number > 0) {
                        add(FastAutoAnswer(number, answer.lowercase()))
                    }
                }
            }
        }.getOrElse { emptyList() }
    }

    fun fastAutoImageRefsFromScrape(questionJson: String): List<FastAutoImageRef> {
        return runCatching {
            val result = mutableListOf<FastAutoImageRef>()
            val questions = JSONArray(questionJson)
            for (i in 0 until questions.length()) {
                val question = questions.optJSONObject(i) ?: continue
                val images = question.optJSONArray("images") ?: continue
                for (j in 0 until images.length()) {
                    val image = images.optJSONObject(j) ?: continue
                    val imageKey = image.optString("imageKey").trim()
                    val url = image.optString("url").trim()
                    if (imageKey.isBlank() || url.isBlank()) continue
                    result += FastAutoImageRef(
                        imageKey = imageKey,
                        url = url,
                        questionNumber = image.optInt("questionNumber", question.optInt("number", i + 1)),
                        area = image.optString("area").trim(),
                        choice = image.optString("choice").trim().takeIf { it.isNotBlank() && it != "null" },
                        index = image.optInt("index", 1)
                    )
                }
            }
            result.distinctBy { it.imageKey }
        }.getOrDefault(emptyList())
    }

    fun fastAutoBatchesFromScrape(
        questionJson: String,
        batchSize: Int = FAST_AUTO_BATCH_SIZE
    ): List<FastAutoBatch> {
        return runCatching {
            val questionsJson = JSONArray(questionJson)
            val questions = buildList {
                for (i in 0 until questionsJson.length()) {
                    val question = questionsJson.optJSONObject(i) ?: continue
                    val number = question.optInt("number", i + 1)
                    val imageKeys = buildSet {
                        val images = question.optJSONArray("images") ?: JSONArray()
                        for (j in 0 until images.length()) {
                            val key = images.optJSONObject(j)?.optString("imageKey").orEmpty().trim()
                            if (key.isNotBlank()) add(key)
                        }
                    }
                    add(FastAutoQuestion(number, question, imageKeys))
                }
            }
            questions.chunked(batchSize.coerceAtLeast(1)).mapIndexed { index, chunk ->
                val array = JSONArray()
                chunk.forEach { array.put(JSONObject(it.json.toString())) }
                FastAutoBatch(
                    index = index + 1,
                    questionJson = array.toString(),
                    questionNumbers = chunk.map { it.number },
                    imageKeys = chunk.flatMap { it.imageKeys }.toSet()
                )
            }
        }.getOrDefault(emptyList())
    }

    fun validateFastAutoBatchAnswers(
        batch: FastAutoBatch,
        answers: List<FastAutoAnswer>
    ): List<FastAutoAnswer>? {
        val allowed = batch.questionNumbers.toSet()
        val byNumber = linkedMapOf<Int, FastAutoAnswer>()
        answers.forEach { answer ->
            if (answer.number in allowed) {
                byNumber[answer.number] = answer
            }
        }
        if (!allowed.all { it in byNumber }) return null
        return batch.questionNumbers.map { byNumber.getValue(it) }
    }

    fun decodeEvaluatedText(value: String?): String {
        if (value == null || value == "null" || value == "\"\"") return ""
        return runCatching {
            JSONArray("[$value]").optString(0, "")
        }.getOrElse {
            value.trim().removePrefix("\"").removeSuffix("\"")
        }
    }

    private fun autoPreviewJson(preview: AutoPreview): JSONObject {
        return JSONObject()
            .put("questionNumber", preview.questionNumber)
            .put("question", preview.question)
            .put(
                "options",
                JSONObject()
                    .put("a", preview.options["a"].orEmpty())
                    .put("b", preview.options["b"].orEmpty())
                    .put("c", preview.options["c"].orEmpty())
                    .put("d", preview.options["d"].orEmpty())
                    .put("e", preview.options["e"].orEmpty())
            )
            .put("visualDescription", preview.visualDescription)
            .put("notes", preview.notes)
    }

    private fun jsonObjectFromText(text: String): JSONObject? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { JSONObject(text.substring(start, end + 1)) }.getOrNull()
    }

    private fun normalizeFastAnswer(value: String?): String? {
        val text = value?.trim()?.uppercase().orEmpty()
        if (text.length != 1) return null
        val answer = text.first()
        return if (answer in 'A'..'E') answer.toString() else null
    }

    val VALID_OPTIONS = setOf("a", "b", "c", "d", "e")
}
