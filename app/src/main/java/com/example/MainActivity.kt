package com.example

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        createNotificationChannel(this)

        setContent {
            MyApplicationTheme {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = Color(0xFF050508) // Sophisticated Dark Theme Background
                ) { innerPadding ->
                    RevisionMatrixDashboard(
                        modifier = Modifier.padding(innerPadding),
                        activityContext = this
                    )
                }
            }
        }
    }
}

// Android High Priority Notifications Setup
private const val CHANNEL_ID = "MATRIX_REVISION_CHANNEL"
private fun createNotificationChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val name = "Matrix Recall Notifications"
        val descriptionText = "High-priority Ebbinghaus repetition alerts for JEE Preparation."
        val importance = NotificationManager.IMPORTANCE_HIGH
        val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
            description = descriptionText
            enableLights(true)
            lightColor = 0xFF6366F1.toInt()
            enableVibration(true)
        }
        val notificationManager: NotificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(channel)
    }
}

@android.annotation.SuppressLint("NotificationPermission")
fun triggerHighPriorityNotification(context: Context, title: String, text: String) {
    val builder = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_notify_chat)
        .setContentTitle(title)
        .setContentText(text)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setAutoCancel(true)
        .setDefaults(NotificationCompat.DEFAULT_ALL)

    val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    notificationManager.notify(System.currentTimeMillis().toInt(), builder.build())
}

@Composable
fun RevisionMatrixDashboard(
    modifier: Modifier = Modifier,
    activityContext: Context
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Dashboard State
    var topics by remember { mutableStateOf<List<Topic>>(emptyList()) }
    var currentFilter by remember { mutableStateOf("All") }
    var activeTab by remember { mutableStateOf("Timeline") } // "Timeline" or "Mistake Notebooks"

    // Gemini Goal state
    var broadGoalInput by remember { mutableStateOf("") }
    var isDecomposingGoal by remember { mutableStateOf(false) }
    var geminiSuggestions by remember { mutableStateOf<List<Map<String, String>>>(emptyList()) }
    var userLogsList by remember { mutableStateOf<List<String>>(emptyList()) }

    // Floating Modal / Input state for manual addition
    var isManuallyAddingTopic by remember { mutableStateOf(false) }
    var newTopicName by remember { mutableStateOf("") }
    var newTopicSubject by remember { mutableStateOf("Physics") }

    // Live Clock & Calendar ticks
    var systemTime by remember { mutableStateOf(System.currentTimeMillis()) }

    // First open silence setup (Silences 'catch-up' triggers on cold boot)
    var isColdBootSilenced by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        // Load persistency state
        topics = DashboardRepository.loadTopics(context)
        
        // Push initial boot trace log
        addLog(logs = { userLogsList = it }, currentLogs = userLogsList, msg = "[ServiceWorker] sw.js registered. Active with priority High.")
        addLog(logs = { userLogsList = it }, currentLogs = userLogsList, msg = "[System] Ebbinghaus matrix models calibrated. Silence catch-up alerts on boot: Active.")
        
        // Wait 2 seconds, then mark cold boot catch-up notifications as settled
        delay(2000L)
        isColdBootSilenced = false
        addLog(logs = { userLogsList = it }, currentLogs = userLogsList, msg = "[System] Matrix initialization phase complete. Monitoring live curves...")

        // Infinite Clock ticks
        while (true) {
            systemTime = System.currentTimeMillis()
            delay(1000L)
        }
    }

    // Study Next logic: Scan all topics to find those with 'DUE NOW' or 'OVERDUE' tasks
    val urgentRevisionTopic = remember(topics, systemTime) {
        topics.filter { it.isRevisionDueOrOverdue(systemTime) }
            .maxByOrNull { it.calculateForgettingRisk(systemTime) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. HEADER BRAND & LIVE DATE CLOCK
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0x33818CF8), RoundedCornerShape(12.dp)), // Sophisticated Indigo Border (20% alpha)
            colors = CardDefaults.cardColors(containerColor = Color(0x660F172A)) // bg-slate-900/40 glassmorphism model
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Elegant Icon box with glow styling
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF4F46E5))
                                .border(1.dp, Color(0xFF818CF8), RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Logo icon",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "REVISION FLOW ",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    letterSpacing = 0.5.sp
                                )
                                Text(
                                    text = "MATRIX PRO",
                                    color = Color(0xFF818CF8),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    letterSpacing = 0.5.sp
                                )
                            }
                            Text(
                                text = "SYSTEM VERSION 15.2.0_STABLE",
                                color = Color(0x99818CF8),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp,
                                modifier = Modifier.padding(top = 1.dp)
                            )
                        }
                    }

                    // Session/D-day Column & Status
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0x1A818CF8))
                                .border(1.dp, Color(0x4D818CF8), RoundedCornerShape(4.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "JEE MAINS 2025: D-84",
                                color = Color(0xFF818CF8),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 0.5.sp
                            )
                        }
                    }
                }

                Divider(color = Color(0x33818CF8)) // Premium thin divider matching outline colors

                // LIVE CLOCK & CALENDAR
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        val dateFormatter = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault())
                        Text(
                            text = dateFormatter.format(Date(systemTime)).uppercase(),
                            color = Color(0xFF8E8E9F),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF10B981))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "SW STATUS: CONFIGURED & ACTIVE",
                                color = Color(0xFF10B981),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Ticking Clock with beautiful Indigo Mono Display
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End
                    ) {
                        Text(
                            text = "SESSION ACTIVE: ",
                            color = Color(0xFF64748B),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        val timeFormatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                        Text(
                            text = timeFormatter.format(Date(systemTime)),
                            color = Color(0xFF818CF8),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.sp
                        )
                    }
                }
            }
        }

        // 2. HIGH PRIORITY STUDY NEXT BANNER (Appears strictly when task is DUE/OVERDUE)
        AnimatedVisibility(
            visible = urgentRevisionTopic != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            urgentRevisionTopic?.let { topic ->
                val risk = topic.calculateForgettingRisk(systemTime)
                val activeMilestone = topic.getActiveMilestone()
                
                val bannerBrush = Brush.linearGradient(
                    colors = listOf(Color(0x33EF4444), Color(0x194F46E5)) // Red-500/20 to Indigo-500/10 blend
                )
                
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0x66EF4444), RoundedCornerShape(12.dp)), // Sophisticated Red Border
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bannerBrush)
                    ) {
                        // Priority Badge positioned on top-right
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .background(Color(0xFFEF4444), RoundedCornerShape(bottomStart = 8.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "PRIORITY ALPHA",
                                color = Color.White,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 20.dp, bottom = 20.dp, start = 16.dp, end = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x4DEF4444))
                                    .border(1.dp, Color(0xFFEF4444), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = "Critical Warning",
                                    tint = Color(0xFFEF4444),
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "EBBINGHAUS INTEGRITY CRITICAL",
                                    color = Color(0xFFEF4444),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    letterSpacing = 1.sp
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = topic.name,
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Active Interval: ${activeMilestone?.label ?: "Same Day"} | ${topic.getOverdueText(systemTime)}",
                                    color = Color(0xFFFCA5A5),
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }

                            Button(
                                onClick = {
                                    // Mark the current overdue milestone as completed
                                    activeMilestone?.let { m ->
                                        val now = System.currentTimeMillis()
                                        m.isCompleted = true
                                        m.completedAt = now
                                        
                                        // Unlock and prime schedule for the next milestone (index + 1)
                                        if (m.index < 6) {
                                            val next = topic.milestones[m.index + 1]
                                            next.isUnlocked = true
                                            next.dueAt = now + (next.intervalHours * 60 * 60 * 1000L)
                                            
                                            // Push actual background Android Notification simulation
                                            val notifyText = "Next milestone (${next.label}) scheduled! Interval starts."
                                            triggerHighPriorityNotification(context, "Milestone '${m.label}' Complete", "'${topic.name}' is registered. Prepare for next recall stage.")
                                            addLog(logs = { userLogsList = it }, currentLogs = userLogsList, msg = "[ServiceWorker] Completed ${m.label} for '${topic.name}'. Registered ${next.label}.")
                                        } else {
                                            triggerHighPriorityNotification(context, "Subject Harvest Complete 🎉", "'${topic.name}' has achieved 100% long-term cognitive lock!")
                                            addLog(logs = { userLogsList = it }, currentLogs = userLogsList, msg = "[ServiceWorker] Finished full Ebbinghaus cycle for '${topic.name}'!")
                                        }
                                        
                                        // Save state
                                        DashboardRepository.saveTopics(context, topics)
                                        // Reset/trigger local recomposition trigger
                                        topics = topics.toList()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "BEGIN NOW",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. AI POWERED 'GOAL BOX' WITH GEMINI 3.5 FLASH
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0x33818CF8), RoundedCornerShape(12.dp)), // Sophisticated 20% Indigo Board
            colors = CardDefaults.cardColors(containerColor = Color(0x660F172A)) // bg-slate-900/40 glassmorphic card
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "AI Goal Planner",
                            tint = Color(0xFF818CF8),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "AI COGNITIVE GOAL TRANSLATOR",
                            color = Color(0xFF818CF8),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }

                    // Tiny Badge
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0x33818CF8))
                            .border(1.dp, Color(0x66818CF8), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "GEMINI 3.5 FLASH",
                            color = Color(0xFFC7D2FE),
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                Text(
                    text = "Enter a broad study goal. The AI will break it down into smaller sub-tasks and map an optimal Ebbinghaus milestone schedule.",
                    color = Color(0xFFA5B4FC),
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextField(
                        value = broadGoalInput,
                        onValueChange = { broadGoalInput = it },
                        placeholder = { 
                            Text(
                                "e.g. Master Ionic Equilibrium & solve 40 MCQ formulas", 
                                color = Color(0x80818CF8),
                                fontSize = 12.sp
                            ) 
                        },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color(0xFF030305),
                            unfocusedContainerColor = Color(0xFF030305),
                            disabledContainerColor = Color(0xFF030305),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedIndicatorColor = Color(0xFF6366F1),
                            unfocusedIndicatorColor = Color(0x33818CF8)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                        shape = RoundedCornerShape(8.dp),
                        singleLine = true
                    )

                    Button(
                        onClick = {
                            if (broadGoalInput.isBlank()) {
                                Toast.makeText(context, "Goal box is empty", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            isDecomposingGoal = true
                            addLog(logs = { userLogsList = it }, currentLogs = userLogsList, msg = "[Gemini] Translating cognitive goal: '$broadGoalInput'...")
                            
                            scope.launch {
                                val listJson = GeminiGoalService.decomposeGoal(broadGoalInput)
                                val converted = mutableListOf<Map<String, String>>()
                                for (obj in listJson) {
                                    converted.add(mapOf(
                                        "title" to obj.optString("title", "JEE Topic"),
                                        "subject" to obj.optString("subject", "Physics"),
                                        "formulas" to obj.optString("formulas", "Log formulas for JEE revision.")
                                    ))
                                }
                                geminiSuggestions = converted
                                isDecomposingGoal = false
                                addLog(logs = { userLogsList = it }, currentLogs = userLogsList, msg = "[Gemini] Successfully retrieved 3 structural subtasks.")
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4F46E5)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(52.dp),
                        enabled = !isDecomposingGoal
                    ) {
                        if (isDecomposingGoal) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Send,
                                contentDescription = "Send",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Expand Suggestions list from Gemini API
                AnimatedVisibility(
                    visible = geminiSuggestions.isNotEmpty(),
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "SUGGESTED BREAKDOWN FOR SYSTEM INJECTION:",
                            color = Color(0xFFE0E7FF),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            letterSpacing = 1.sp
                        )

                        geminiSuggestions.forEach { item ->
                            val title = item["title"] ?: ""
                            val subject = item["subject"] ?: ""
                            val formulas = item["formulas"] ?: ""
                            
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, Color(0xFF312E81), RoundedCornerShape(8.dp)),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF0C0A1C))
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = title,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )

                                        val badgeColor = when (subject) {
                                            "Physics" -> Color(0xFF6366F1)
                                            "Chemistry" -> Color(0xFFF59E0B)
                                            else -> Color(0xFFEC4899)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(badgeColor.copy(alpha = 0.2f))
                                                .border(1.dp, badgeColor.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = subject.uppercase(),
                                                color = badgeColor,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 8.sp,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = formulas,
                                        color = Color(0xFFC7D2FE),
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = { geminiSuggestions = emptyList() },
                                colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFD1D5DB))
                            ) {
                                Text("CLEAR", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            }
                            
                            Spacer(modifier = Modifier.width(8.dp))
                            
                            Button(
                                onClick = {
                                    // Inject recommendations into our current Ebbinghaus curves
                                    val now = System.currentTimeMillis()
                                    val newTopics = topics.toMutableList()
                                    
                                    geminiSuggestions.forEach { item ->
                                        newTopics.add(
                                            Topic(
                                                name = item["title"] ?: "JEE Goal Task",
                                                subject = item["subject"] ?: "Physics",
                                                createdAt = now,
                                                mistakeNotebook = item["formulas"] ?: "",
                                                milestones = Milestone.createInitialMilestones(now)
                                            )
                                        )
                                    }
                                    
                                    topics = newTopics
                                    DashboardRepository.saveTopics(context, topics)
                                    
                                    addLog(logs = { userLogsList = it }, currentLogs = userLogsList, msg = "[System] Injected 3 Ebbinghaus metrics from goal decomposition.")
                                    triggerHighPriorityNotification(context, "Cognitive Inject Completed 🔮", "Added 3 structured subtopics to Ebbinghaus recall matrices.")
                                    
                                    // Reset suggestions
                                    geminiSuggestions = emptyList()
                                    broadGoalInput = ""
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    "INJECT CHANNELS",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. MAIN COGNITIVE REVISION SPACE / BOTTOM SECTIONS
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0x33818CF8), RoundedCornerShape(12.dp)), // Sophisticated Indigo Border (20% alpha)
            colors = CardDefaults.cardColors(containerColor = Color(0x660F172A)) // bg-slate-900/40 glassmorphic card style
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Section Title + FILTER CHIPS
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "EBBINGHAUS MATRIX COMPLIANCE",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp
                    )

                    Button(
                        onClick = { isManuallyAddingTopic = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0x1A818CF8)),
                        border = borderStroke(1.dp, Color(0x4D818CF8)),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add", tint = Color(0xFF818CF8), modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("ADD TOPIC", color = Color(0xFF818CF8), fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }
                }

                // Filter tabs Scroll
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf("All", "Physics", "Chemistry", "Mathematics").forEach { subj ->
                        val isSelected = currentFilter == subj
                        val chipColor = if (isSelected) Color(0xFF4F46E5) else Color(0x14818CF8)
                        val textColor = if (isSelected) Color.White else Color(0xFF8E8E9F)
                        val strokeColor = if (isSelected) Color(0xFF818CF8) else Color(0x1A818CF8)
                        
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(chipColor)
                                .border(1.dp, strokeColor, RoundedCornerShape(6.dp))
                                .clickable { currentFilter = subj }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = subj.uppercase(),
                                color = textColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }

                // Switch tabs (Matrix Progression vs Notebook Overview)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val views = listOf("Timeline", "Mistake Notebooks")
                    views.forEach { view ->
                        val isSelected = activeTab == view
                        val bg = if (isSelected) Color(0x1A818CF8) else Color.Transparent
                        val textCol = if (isSelected) Color(0xFF818CF8) else Color(0xFF64748B)
                        val borderMod = if (isSelected) Modifier.border(1.dp, Color(0x33818CF8), RoundedCornerShape(6.dp)) else Modifier
                        
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(bg)
                                .then(borderMod)
                                .clickable { activeTab = view }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = view.uppercase(),
                                color = textCol,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }

                Divider(color = Color(0x33818CF8))

                // TOPIC SELECTION GRID
                val filteredTopics = topics.filter { 
                    currentFilter == "All" || it.subject == currentFilter
                }

                if (filteredTopics.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No study channels loaded for $currentFilter.",
                            color = Color(0xFF525265),
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    filteredTopics.forEach { topic ->
                        // Topic bento glass-card
                        TopicComplianceCard(
                            topic = topic,
                            systemTime = systemTime,
                            activeTab = activeTab,
                            onTopicChanged = { updatedTopic ->
                                val index = topics.indexOfFirst { it.id == updatedTopic.id }
                                if (index != -1) {
                                    val newList = topics.toMutableList()
                                    newList[index] = updatedTopic
                                    topics = newList
                                    DashboardRepository.saveTopics(context, topics)
                                }
                            },
                            onTriggerLog = { msg ->
                                addLog(logs = { userLogsList = it }, currentLogs = userLogsList, msg = msg)
                            },
                            context = context
                        )
                    }
                }
            }
        }

        // 5. PWA SERVICE WORKER LOGGING INTERACTION MATRIX (Terminal Screen)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0x33818CF8), RoundedCornerShape(12.dp)), // Sophisticated Indigo Border
            colors = CardDefaults.cardColors(containerColor = Color(0x660F172A)) // bg-slate-900/40 glassmorphic card style
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444))
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "BACKGROUND SERVICE WORKER ALERT LOGS",
                            color = Color(0xFF8E8E9F),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    // Simulated push test
                    Button(
                        onClick = {
                            val activePrompt = urgentRevisionTopic?.let {
                                "MATRIX RECALL NEEDED: Revision for '${it.name}' remains overdue (${it.calculateForgettingRisk(systemTime)}% Risk)!"
                            } ?: "EBBINGHAUS AUDIT: All active metrics calibrated inside risk thresholds."
                            
                            triggerHighPriorityNotification(context, "ServiceWorker Push Trigger", activePrompt)
                            addLog(logs = { userLogsList = it }, currentLogs = userLogsList, msg = "[ServiceWorker] ServiceWorkerRegistration.showNotification pushed.")
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0x1A818CF8)),
                        border = borderStroke(1.dp, Color(0x33818CF8)),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(26.dp)
                    ) {
                        Text("TEST SW PUSH", color = Color(0xFF818CF8), fontSize = 9.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Scroll Terminal Log list
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(82.dp)
                        .border(1.dp, Color(0x1F818CF8), RoundedCornerShape(6.dp)),
                    colors = CardDefaults.cardColors(containerColor = Color(0x66000000)) // Black translucent terminal
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState(), reverseScrolling = true)
                            .padding(8.dp)
                    ) {
                        if (userLogsList.isEmpty()) {
                            Text(
                                "No logs tracked yet. Push audit parameters calibration verified.",
                                color = Color(0xFF475569),
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        } else {
                            userLogsList.forEach { log ->
                                Text(
                                    text = log,
                                    color = Color(0xFF10B981), // Terminal Green
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // MANUAL TOPIC ADDITION DIALOG MODAL
    if (isManuallyAddingTopic) {
        AlertDialog(
            onDismissRequest = { isManuallyAddingTopic = false },
            title = {
                Text(
                    "INJECT JEE COGNITIVE TOPIC",
                    color = Color.White,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = newTopicName,
                        onValueChange = { newTopicName = it },
                        label = { Text("Topic Name") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF6366F1),
                            unfocusedBorderColor = Color(0x33818CF8)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Column {
                        Text(
                            "Subject Domain:",
                            color = Color(0xFF9CA3AF),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Physics", "Chemistry", "Mathematics").forEach { sub ->
                                val isSubSelected = newTopicSubject == sub
                                val btnCol = if (isSubSelected) Color(0xFF4F46E5) else Color(0x1F818CF8)
                                val strokeCol = if (isSubSelected) Color(0xFF818CF8) else Color(0x1A818CF8)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(btnCol)
                                        .border(1.dp, strokeCol, RoundedCornerShape(6.dp))
                                        .clickable { newTopicSubject = sub }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        sub,
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newTopicName.isBlank()) {
                            Toast.makeText(context, "Please enter a valid name", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        val now = System.currentTimeMillis()
                        val injected = Topic(
                            name = newTopicName,
                            subject = newTopicSubject,
                            createdAt = now,
                            milestones = Milestone.createInitialMilestones(now)
                        )
                        val listCopy = topics.toMutableList()
                        listCopy.add(injected)
                        topics = listCopy
                        DashboardRepository.saveTopics(context, topics)
                        
                        addLog(logs = { userLogsList = it }, currentLogs = userLogsList, msg = "[System] Created matrix channel for '$newTopicName'. Same Day unlocked.")
                        triggerHighPriorityNotification(context, "Ebbinghaus Calibration Locked 🔒", "Subject channel added for '$newTopicName'. same Day recall window active.")
                        
                        // Close Modal
                        newTopicName = ""
                        isManuallyAddingTopic = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                ) {
                    Text("INJECT CHANNEL", fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { isManuallyAddingTopic = false }) {
                    Text("ABORT", color = Color(0xFFEF4444), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
            },
            containerColor = Color(0xFF111827)
        )
    }
}

// TOPIC COMPLIANCE ROW DISPLAY COMPONENT
@Composable
fun TopicComplianceCard(
    topic: Topic,
    systemTime: Long,
    activeTab: String,
    onTopicChanged: (Topic) -> Unit,
    onTriggerLog: (String) -> Unit,
    context: Context
) {
    val riskVal = topic.calculateForgettingRisk(systemTime)
    val overdueText = topic.getOverdueText(systemTime)
    val activeMilestone = topic.getActiveMilestone()

    // Determine subject tag colors
    val subjectColor = when (topic.subject) {
        "Physics" -> Color(0xFF818CF8) // Glowing Indigo
        "Chemistry" -> Color(0xFFFBBF24) // Amber Yellow
        else -> Color(0xFFF472B6) // Magenta/Pink
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0x33818CF8), RoundedCornerShape(10.dp)), // Glowing subtle 20% Indigo Board
        colors = CardDefaults.cardColors(containerColor = Color(0x660A0A14)) // bg-slate-950/40 glassmorphic card
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Header: Subject Badge + Name + Risk indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(subjectColor.copy(alpha = 0.15f))
                            .border(1.dp, subjectColor.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = topic.subject.uppercase(),
                            color = subjectColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 8.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = topic.name,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // RISK BADGE
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "RISK:",
                        color = Color(0xFF8E8E9F),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "$riskVal%",
                        color = if (riskVal > 60) Color(0xFFEF4444) else if (riskVal > 30) Color(0xFFF59E0B) else Color(0xFF10B981),
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // RISK CURVE METER (Dynamic Red indicator progress bar)
            Column(modifier = Modifier.fillMaxWidth()) {
                val animatedProgress by animateFloatAsState(
                    targetValue = riskVal.toFloat() / 100f,
                    animationSpec = tween(500, easing = LinearEasing)
                )

                LinearProgressIndicator(
                    progress = { animatedProgress },
                    color = if (riskVal > 60) Color(0xFFEF4444) else if (riskVal > 30) Color(0xFFF59E0B) else Color(0xFF10B981),
                    trackColor = Color(0xFF1E1E28),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                
                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "EBBINGHAUS RETENTION RISK INDEX",
                        color = Color(0xFF525265),
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        text = overdueText.uppercase(),
                        color = if (topic.isRevisionDueOrOverdue(systemTime)) Color(0xFFEF4444) else Color(0xFF8E8E9F),
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // TAB CONDITIONAL DISPLAYS: Timeline versus Mistakes Notepad
            if (activeTab == "Timeline") {
                // 7 MILESTONES EBBINGHAUS HORIZONTAL MATRIX
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    topic.milestones.forEach { m ->
                        val isLocked = !m.isUnlocked
                        val isDone = m.isCompleted
                        val isActive = m.isUnlocked && !m.isCompleted

                        val bg = when {
                            isDone -> Color(0x2610B981) // Translucent Emerald Green (15% alpha)
                            isActive -> Color(0x26818CF8) // Translucent Indigo (15% alpha)
                            else -> Color(0x0AFFFFFF) // Muted Gray
                        }

                        val border = when {
                            isDone -> Color(0xFF10B981)
                            isActive -> Color(0xFF818CF8)
                            else -> Color(0x3394A3B8)
                        }

                        val txtColor = when {
                            isDone -> Color(0xFF34D399) // Emerald Mint
                            isActive -> Color(0xFFC7D2FE) // Indigo Violet
                            else -> Color(0xFF475569)
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(bg)
                                .border(1.dp, border, RoundedCornerShape(8.dp))
                                .clickable(enabled = m.isUnlocked) {
                                    if (isDone) {
                                        Toast.makeText(context, "${m.label} is already logged complete.", Toast.LENGTH_SHORT).show()
                                    } else {
                                        // Complete the milestone
                                        val now = System.currentTimeMillis()
                                        m.isCompleted = true
                                        m.completedAt = now
                                        onTriggerLog("[ServiceWorker] Action Completed: '${m.label}' sequence locked for '${topic.name}'.")

                                        // Set the next milestone unlocked and scheduled
                                        if (m.index < 6) {
                                            val next = topic.milestones[m.index + 1]
                                            next.isUnlocked = true
                                            next.dueAt = now + (next.intervalHours * 3600000L)
                                            onTriggerLog("[ServiceWorker] Scheduled: Recall channel '${next.label}' primed for '${topic.name}' (${next.intervalHours}h window).")
                                            triggerHighPriorityNotification(context, "Spaced Repetitive Lock 🟢", "Completed '${m.label}' recall. Next task scheduled in ${next.intervalHours} hours.")
                                        } else {
                                            onTriggerLog("[System] Fully complied long term memory locked for topic: ${topic.name}.")
                                            triggerHighPriorityNotification(context, "Advanced Cognitive Lock Achieved 🚀", "100% long-term recall index unlocked for '${topic.name}'.")
                                        }

                                        onTopicChanged(topic)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = m.label.uppercase(),
                                    color = txtColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val iconToShow = if (isDone) Icons.Default.Check else if (isLocked) Icons.Default.Lock else Icons.Default.Refresh
                                    Icon(
                                        imageVector = iconToShow,
                                        contentDescription = "Milestone Status",
                                        tint = txtColor.copy(alpha = 0.8f),
                                        modifier = Modifier.size(9.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = if (isDone) "DONE" else if (isLocked) "LOCK" else "DUE",
                                        color = txtColor,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // 5. MISTAKE NOTEBOOK (A persistent textarea inside each topic row for core formulas)
                var notebookInput by remember(topic.id) { mutableStateOf(topic.mistakeNotebook) }
                
                LaunchedEffect(notebookInput) {
                    if (notebookInput != topic.mistakeNotebook) {
                        topic.mistakeNotebook = notebookInput
                        onTopicChanged(topic) // Auto saves! No button click required
                    }
                }

                OutlinedTextField(
                    value = notebookInput,
                    onValueChange = { notebookInput = it },
                    placeholder = { 
                        Text(
                            "Log formulas, tricky reactions, key mechanisms, and common calculations for this topic here. Saves automatically...",
                            color = Color(0x80818CF8),
                            fontSize = 11.sp
                        ) 
                    },
                    textStyle = TextStyle(
                        color = Color.White,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color(0xFF030305),
                        unfocusedContainerColor = Color(0xFF030305),
                        focusedBorderColor = Color(0xFF6366F1),
                        unfocusedBorderColor = Color(0xFF1E1F29)
                    ),
                    shape = RoundedCornerShape(8.dp)
                )

                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, contentDescription = "Saves automatically", tint = Color(0xFF059669), modifier = Modifier.size(10.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        "PERSISTENT MISTAKE NOTEBOOK: LIVE FORMULA ENGINE ACTIVATED & SYNCED IN LOCALSTORAGE",
                        color = Color(0xFF10B981),
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

// LOG ACCUMULATOR HELPER
private fun addLog(
    logs: (List<String>) -> Unit,
    currentLogs: List<String>,
    msg: String
) {
    val df = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    val timestamp = df.format(Date())
    val formatted = "[$timestamp] $msg"
    val mutable = currentLogs.toMutableList()
    mutable.add(0, formatted) // Prepends log item
    if (mutable.size > 14) {
        mutable.removeAt(mutable.size - 1)
    }
    logs(mutable)
}

// Border Stroke Helper
private fun borderStroke(width: androidx.compose.ui.unit.Dp, color: Color) = 
    androidx.compose.foundation.BorderStroke(width, color)
