package com.example

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

// 1. DATA MODELS FOR EBBINGHAUS MATRIX
data class Milestone(
    val index: Int,             // 0 to 6
    val label: String,          // Same Day, Day 1, Day 2, etc.
    val intervalHours: Int,     // Interval to wait before this becomes due (0, 24, 48, 96, 168, 360, 720)
    var isUnlocked: Boolean,
    var isCompleted: Boolean,
    var completedAt: Long? = null,
    var dueAt: Long? = null
) {
    fun toJSON(): JSONObject {
        val jo = JSONObject()
        jo.put("index", index)
        jo.put("label", label)
        jo.put("intervalHours", intervalHours)
        jo.put("isUnlocked", isUnlocked)
        jo.put("isCompleted", isCompleted)
        jo.put("completedAt", completedAt ?: -1L)
        jo.put("dueAt", dueAt ?: -1L)
        return jo
    }

    companion object {
        fun fromJSON(jo: JSONObject): Milestone {
            val completedAtVal = jo.optLong("completedAt", -1L)
            val dueAtVal = jo.optLong("dueAt", -1L)
            return Milestone(
                index = jo.getInt("index"),
                label = jo.getString("label"),
                intervalHours = jo.getInt("intervalHours"),
                isUnlocked = jo.getBoolean("isUnlocked"),
                isCompleted = jo.getBoolean("isCompleted"),
                completedAt = if (completedAtVal == -1L) null else completedAtVal,
                dueAt = if (dueAtVal == -1L) null else dueAtVal
            )
        }

        fun createInitialMilestones(createdAt: Long): List<Milestone> {
            return listOf(
                Milestone(index = 0, label = "Same Day", intervalHours = 0, isUnlocked = true, isCompleted = false, completedAt = null, dueAt = createdAt),
                Milestone(index = 1, label = "Day 1", intervalHours = 24, isUnlocked = false, isCompleted = false, completedAt = null, dueAt = null),
                Milestone(index = 2, label = "Day 2", intervalHours = 48, isUnlocked = false, isCompleted = false, completedAt = null, dueAt = null),
                Milestone(index = 3, label = "Day 4", intervalHours = 96, isUnlocked = false, isCompleted = false, completedAt = null, dueAt = null),
                Milestone(index = 4, label = "Day 7", intervalHours = 168, isUnlocked = false, isCompleted = false, completedAt = null, dueAt = null),
                Milestone(index = 5, label = "Day 15", intervalHours = 360, isUnlocked = false, isCompleted = false, completedAt = null, dueAt = null),
                Milestone(index = 6, label = "Day 30", intervalHours = 720, isUnlocked = false, isCompleted = false, completedAt = null, dueAt = null)
            )
        }
    }
}

data class Topic(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val subject: String, // "Physics", "Chemistry", "Mathematics"
    val createdAt: Long = System.currentTimeMillis(),
    var mistakeNotebook: String = "",
    val milestones: List<Milestone>
) {
    fun toJSON(): JSONObject {
        val jo = JSONObject()
        jo.put("id", id)
        jo.put("name", name)
        jo.put("subject", subject)
        jo.put("createdAt", createdAt)
        jo.put("mistakeNotebook", mistakeNotebook)
        val ja = JSONArray()
        for (m in milestones) {
            ja.put(m.toJSON())
        }
        jo.put("milestones", ja)
        return jo
    }

    companion object {
        fun fromJSON(jo: JSONObject): Topic {
            val id = jo.optString("id", UUID.randomUUID().toString())
            val name = jo.getString("name")
            val subject = jo.getString("subject")
            val createdAt = jo.optLong("createdAt", System.currentTimeMillis())
            val mistakeNotebook = jo.optString("mistakeNotebook", "")
            val ja = jo.getJSONArray("milestones")
            val milestones = mutableListOf<Milestone>()
            for (i in 0 until ja.length()) {
                milestones.add(Milestone.fromJSON(ja.getJSONObject(i)))
            }
            return Topic(id, name, subject, createdAt, mistakeNotebook, milestones)
        }
    }

    // 2. RISK METER & OVERDUE HOUR CALCULATIONS
    fun getActiveMilestone(): Milestone? {
        return milestones.firstOrNull { m -> m.isUnlocked && !m.isCompleted }
    }

    fun calculateForgettingRisk(currentTime: Long): Int {
        val active = getActiveMilestone() ?: return 0 // Fully complete, risk is 0
        val due = active.dueAt ?: return 0
        
        return if (currentTime < due) {
            // Milestone unlocked but not yet overdue
            val previousCompletionTime = if (active.index == 0) {
                createdAt
            } else {
                milestones[active.index - 1].completedAt ?: createdAt
            }
            val intervalMillis = (active.intervalHours * 60 * 60 * 1000L).coerceAtLeast(1L)
            val timePassedInInterval = (currentTime - previousCompletionTime).coerceAtLeast(0L)
            
            // Risk climbs slowly prior to due time between 5% and 30%
            val progressRatio = timePassedInInterval.toDouble() / intervalMillis.toDouble()
            val baseRisk = 10.0 + (progressRatio * 20.0)
            baseRisk.toInt().coerceIn(5, 30)
        } else {
            // Overdue! Risk climbs by 1.5% for every hour overdue, starting from 30% up to 99%
            val overdueMillis = currentTime - due
            val overdueHours = overdueMillis.toDouble() / (1000.0 * 60.0 * 60.0)
            val addedRisk = overdueHours * 1.5
            val currentRisk = 30.0 + addedRisk
            currentRisk.toInt().coerceIn(30, 99)
        }
    }

    fun isRevisionDueOrOverdue(currentTime: Long): Boolean {
        val active = getActiveMilestone() ?: return false
        val due = active.dueAt ?: return false
        // Revision is due if overdue OR due within the next 1 hour
        return currentTime >= (due - 3600000L)
    }

    fun getOverdueText(currentTime: Long): String {
        val active = getActiveMilestone() ?: return "Complete"
        val due = active.dueAt ?: return "Locked"
        
        return if (currentTime < due) {
            val remainMillis = due - currentTime
            val hours = TimeUnit.MILLISECONDS.toHours(remainMillis)
            val mins = TimeUnit.MILLISECONDS.toMinutes(remainMillis) % 60
            if (hours > 0) {
                "Due in ${hours}h ${mins}m"
            } else {
                "Due in ${mins}m"
            }
        } else {
            val overdueMillis = currentTime - due
            val hours = TimeUnit.MILLISECONDS.toHours(overdueMillis)
            val mins = TimeUnit.MILLISECONDS.toMinutes(overdueMillis) % 60
            if (hours > 0) {
                "Overdue by ${hours}h ${mins}m ⚠️"
            } else {
                "Overdue by ${mins}m ⚠️"
            }
        }
    }
}

// 3. PERSISTENCE ENGINE (LOCAL STORAGE REPLICA)
object DashboardRepository {
    private const val PREFS_NAME = "RevisionFlowMatrixPrefs"
    private const val KEY_TOPICS = "topics_json_array"

    fun loadTopics(context: Context): List<Topic> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val jsonStr = prefs.getString(KEY_TOPICS, null) ?: return getSampleJEETopics()
        
        return try {
            val ja = JSONArray(jsonStr)
            val list = mutableListOf<Topic>()
            for (i in 0 until ja.length()) {
                list.add(Topic.fromJSON(ja.getJSONObject(i)))
            }
            list
        } catch (e: Exception) {
            Log.e("DashboardRepository", "Error parsing topics JSON, loading samples instead", e)
            getSampleJEETopics()
        }
    }

    fun saveTopics(context: Context, topics: List<Topic>) {
        val ja = JSONArray()
        for (t in topics) {
            ja.put(t.toJSON())
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TOPICS, ja.toString())
            .apply()
    }

    private fun getSampleJEETopics(): List<Topic> {
        val now = System.currentTimeMillis()
        val p1 = Topic(
            name = "Rotational Mechanics & Moments",
            subject = "Physics",
            createdAt = now - 3 * 3600 * 1000, // Created 3 hours ago
            mistakeNotebook = "Always calculate Torque about the instantaneous center of zero velocity when looking at rolling cylinders.\nFormula: I_inst = I_cm + M * R^2",
            milestones = Milestone.createInitialMilestones(now - 3 * 3600 * 1000)
        )
        
        // Let's make one topic already due so we check the 'DUE NOW / OVERDUE' banners
        val c1 = Topic(
            name = "Chemical Bonding & Molecular Orbitals",
            subject = "Chemistry",
            createdAt = now - 25 * 3600 * 1000, // Created 25 hours ago, completed Milestone 0
            mistakeNotebook = "Paramagnetic molecules: O2 is paramagnetic due to 2 unpaired electrons in pi* anti-bonding orbitals.\nBond Order = 0.5 * (N_b - N_a).",
            milestones = Milestone.createInitialMilestones(now - 25 * 3600 * 1000).apply {
                // Same Day completed 24 hours ago
                this[0].isCompleted = true
                this[0].completedAt = now - 24 * 3600 * 1000
                // Day 1 unlocked, due at T_comp_0 + 24 hours = now! It's due right now!
                this[1].isUnlocked = true
                this[1].dueAt = now - 24 * 3600 * 1000 + 24 * 3600 * 1000 // exact current time
            }
        )

        val m1 = Topic(
            name = "Integration by Parts & Reductions",
            subject = "Mathematics",
            createdAt = now,
            mistakeNotebook = "Remember ILATE priority order: Inverse, Logarithmic, Algebraic, Trigonometric, Exponential.",
            milestones = Milestone.createInitialMilestones(now)
        )

        return listOf(p1, c1, m1)
    }
}

// 4. SECURE SERVER-SIDE GEMINI DECOMPOSITION ENGINE
object GeminiGoalService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    suspend fun decomposeGoal(goal: String): List<JSONObject> {
        return withContext(Dispatchers.IO) {
            // Securely access injected GEMINI_API_KEY from BuildConfig which maps to env secrets
            val apiKey = BuildConfig.GEMINI_API_KEY
            if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
                Log.w("GeminiGoalService", "GEMINI_API_KEY is not configured, running local decomposition fallback.")
                return@withContext getLocalFallbackDecomposition(goal)
            }

            try {
                // Model is gemini-3.5-flash as recommended for text/structural tasks in our skill manual
                val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash:generateContent?key=$apiKey"
                
                val prompt = """
                    You are an expert JEE (Joint Entrance Exam) Preparation Coach.
                    A student has set this broad study goal: "$goal".
                    
                    Decompose this goal into exactly 3 highly specific, highly focused study topics/sub-tasks for Physics, Chemistry, or Mathematics.
                    For each sub-task/topic, write:
                    1. A crisp, descriptive title of the sub-task (e.g. "Work-Energy Theorem Application").
                    2. The relevant subject ("Physics", "Chemistry", or "Mathematics").
                    3. A clear list of foundational formulas, concepts, and common traps in the mistake notebook style.
                    
                    You MUST return ONLY a raw JSON array matching this exact format, without markdown block wrappers or markdown formatting:
                    [
                      {
                        "title": "Subtask Title 1",
                        "subject": "Physics",
                        "formulas": "Core formulas: W = Delta K. Commonly forgotten: friction coefficients vary on inclined slopes."
                      },
                      {
                        "title": "Subtask Title 2",
                        "subject": "Mathematics",
                        "formulas": "Core: Definite Integration properties, specifically the King's Rule."
                      },
                      {
                        "title": "Subtask Title 3",
                        "subject": "Chemistry",
                        "formulas": "Mastering the Nernst Equation: E = E0 - (RT/nF)lnQ."
                      }
                    ]
                """.trimIndent()

                val requestJson = JSONObject()
                val contentsArray = JSONArray()
                val contentObj = JSONObject()
                val partsArray = JSONArray()
                val partObj = JSONObject()
                partObj.put("text", prompt)
                partsArray.put(partObj)
                contentObj.put("parts", partsArray)
                contentsArray.put(contentObj)
                requestJson.put("contents", contentsArray)

                // Optional: set response mime type to json inside generationConfig to guarantee clean json
                val genConfig = JSONObject()
                genConfig.put("responseMimeType", "application/json")
                requestJson.put("generationConfig", genConfig)

                val body = requestJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
                val request = Request.Builder()
                    .url(url)
                    .post(body)
                    .addHeader("User-Agent", "aistudio-build") // Telemetry requirement
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.e("GeminiGoalService", "Gemini HTTP response failed with code: ${response.code}")
                        return@withContext getLocalFallbackDecomposition(goal)
                    }

                    val responseBody = response.body?.string() ?: ""
                    val root = JSONObject(responseBody)
                    val textOut = root.getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                        .getJSONObject(0)
                        .getString("text")

                    val cleanedText = textOut.trim().let {
                        // Strip markdown code block boundaries if Gemini still generated them
                        var s = it
                        if (s.startsWith("```json")) {
                            s = s.substring(7)
                        } else if (s.startsWith("```")) {
                            s = s.substring(3)
                        }
                        if (s.endsWith("```")) {
                            s = s.substring(0, s.length - 3)
                        }
                        s.trim()
                    }

                    val ja = JSONArray(cleanedText)
                    val list = mutableListOf<JSONObject>()
                    for (i in 0 until ja.length()) {
                        list.add(ja.getJSONObject(i))
                    }
                    return@withContext list
                }
            } catch (e: Exception) {
                Log.e("GeminiGoalService", "Failure calling Gemini API, running local decomposition fallback", e)
                return@withContext getLocalFallbackDecomposition(goal)
            }
        }
    }

    private fun getLocalFallbackDecomposition(goal: String): List<JSONObject> {
        val list = mutableListOf<JSONObject>()
        
        val isMath = goal.contains("integration", ignoreCase = true) || goal.contains("math", ignoreCase = true) || goal.contains("calculus", ignoreCase = true) || goal.contains("matrix", ignoreCase = true)
        val isChem = goal.contains("bond", ignoreCase = true) || goal.contains("chem", ignoreCase = true) || goal.contains("bonding", ignoreCase = true) || goal.contains("organic", ignoreCase = true)
        
        if (isMath) {
            list.add(JSONObject().apply {
                put("title", "Definite Integrals & King's Property")
                put("subject", "Mathematics")
                put("formulas", "King's Rule: Integral_a_to_b f(x) dx = Integral_a_to_b f(a+b-x) dx. Essential for symmetric limits!")
            })
            list.add(JSONObject().apply {
                put("title", "Integration By Parts Trigonometric Reductions")
                put("subject", "Mathematics")
                put("formulas", "Reductions: I_n = Integral sec^n(x) dx = (sec^{n-2}(x) tan(x))/(n-1) + (n-2)/(n-1) * I_{n-2}. Very common JEE Advanced topic.")
            })
            list.add(JSONObject().apply {
                put("title", "Mistakes Notebook: Log Integrations")
                put("subject", "Mathematics")
                put("formulas", "Never forget the positive domain limit lock when simplifying logarithmic integral answers. Always write log(|x|).")
            })
        } else if (isChem) {
            list.add(JSONObject().apply {
                put("title", "Molecular Orbital Configuration rules")
                put("subject", "Chemistry")
                put("formulas", "For systems with <= 14 electrons: pi_2px = pi_2py comes before sigma_2pz in filling energy order.")
            })
            list.add(JSONObject().apply {
                put("title", "Bond Order & Unpaired Electron magnetism")
                put("subject", "Chemistry")
                put("formulas", "Formula: Bond Order = 0.5 * (N_b - N_a). Check for unpaired electrons to classify spin magnetic behavior.")
            })
            list.add(JSONObject().apply {
                put("title", "VSEPR Shapes & Dipole Moments")
                put("subject", "Chemistry")
                put("formulas", "Always draw lone pairs before calculating dipoles. SF4 has see-saw shape, non-zero net dipole moment.")
            })
        } else {
            // General fallback
            list.add(JSONObject().apply {
                put("title", "Module 1: Concept Mastery & Formula Lock")
                put("subject", "Physics")
                put("formulas", "Revise primary principles from HC Verma and revise core formula notebook definitions.")
            })
            list.add(JSONObject().apply {
                put("title", "Module 2: Previous Year Questions (PYQs)")
                put("subject", "Mathematics")
                put("formulas", "Analyze the last 5 years of JEE Mains and JEE Advanced question matrices.")
            })
            list.add(JSONObject().apply {
                put("title", "Module 3: Speed Mock tests & Error logs")
                put("subject", "Chemistry")
                put("formulas", "Practice 1-hour high-density tests. Log every calculation mistake in the notebook.")
            })
        }
        
        return list
    }
}
