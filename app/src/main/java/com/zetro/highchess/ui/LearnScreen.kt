package com.zetro.highchess.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zetro.highchess.App
import com.zetro.highchess.core.ChessUtil
import com.zetro.highchess.core.HighChessColors
import com.zetro.highchess.core.LocalBoardPalette
import com.zetro.highchess.core.Sfx

data class Lesson(
    val id: String,
    val title: String,
    val subtitle: String,
    val content: String,
    val fen: String? = null,
    val lastMove: String? = null,
    /** Ход-решение задания (UCI). Если null — урок без интерактивного задания. */
    val taskUci: String? = null,
    val taskPrompt: String? = null,
    val taskHint: String? = null,
    val taskWrong: String? = null,
    /** Обязательно ли выполнить задание для зачёта урока. */
    val taskRequired: Boolean = false,
)

private val LESSONS = listOf(
    Lesson(
        id = "board",
        title = "Доска, фигуры и нотация",
        subtitle = "С чего начинается шахматная партия",
        fen = ChessUtil.START_FEN,
        content = "Шахматная доска состоит из 64 клеток: 8 вертикалей (a–h) и 8 горизонталей (1–8). Каждая клетка имеет своё имя, например e4 — центральная клетка.\n\n" +
            "В начале партии у каждого игрока 16 фигур: король, ферзь, две ладьи, два слона, два коня и восемь пешек. Белые стоят на горизонталях 1 и 2, чёрные — на 7 и 8. Ферзь всегда начинает на своей клетке своего цвета: белый ферзь на d1, чёрный — на d8.\n\n" +
            "Белые ходят первыми. Ход — это перемещение одной фигуры по правилам. Взятие — это ход на клетку с фигурой соперника, которая при этом снимается с доски. Брать своего короля или оставлять его под боем нельзя.",
    ),
    Lesson(
        id = "pieces",
        title = "Как ходят фигуры",
        subtitle = "Пешка, конь, слон, ладья, ферзь, король",
        content = "Пешка ходит на одну клетку вперёд по своей вертикали, а с начальной позиции может пойти на две. Бьёт пешка по диагонали на одну клетку вперёд.\n\n" +
            "Конь ходит буквой «Г»: на две клетки по одной оси и на одну по другой. Это единственная фигура, которая перепрыгивает через другие.\n\n" +
            "Слон ходит по диагоналям на любое расстояние. У каждого слона свой цвет клеток — белопольный и чернопольный.\n\n" +
            "Ладья ходит по вертикалям и горизонталям на любое расстояние.\n\n" +
            "Ферзь — самая сильная фигура: он сочетает ходы ладьи и слона.\n\n" +
            "Король ходит на одну клетку в любом направлении. Короля нельзя оставлять под боем.",
    ),
    Lesson(
        id = "check",
        title = "Шах, мат и пат",
        subtitle = "Цель игры и ничья",
        fen = "6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1",
        content = "Шах — это нападение на короля. От шаха нужно обязательно избавиться: отвести короля, закрыть линию атаки или взять атакующую фигуру.\n\n" +
            "Мат — это шах, от которого нет защиты. Игрок, поставивший мат, выигрывает партию.\n\n" +
            "Пат — ситуация, когда у игрока нет ни одного допустимого хода, но его король не под шахом. Это ничья.\n\n" +
            "На доске выше — классическая идея мата по последней горизонтали: ладья с a1 может дать мат королю на g8, если он заперт своими пешками.",
        taskUci = "a1a8",
        taskPrompt = "Найдите мат в один ход белыми.",
        taskHint = "Ладья по открытой вертикали «a» — на a8.",
        taskWrong = "Не совсем. Король на g8 заперт своими пешками f7, g7, h7, поэтому мат даёт ладья по восьмой горизонтали.",
        taskRequired = true,
    ),
    Lesson(
        id = "castling",
        title = "Рокировка и превращение пешки",
        subtitle = "Особые правила шахмат",
        content = "Рокировка — это двойной ход королём и ладьёй. Короткая рокировка: король идёт с e1 на g1, ладья — с h1 на f1. Длинная: король с e1 на c1, ладья с a1 на d1.\n\n" +
            "Рокировку можно делать, только если король и ладья ещё не ходили, между ними нет фигур, король не под шахом и не проходит через битое поле.\n\n" +
            "Когда пешка доходит до последней горизонтали, она превращается в любую фигуру своего цвета — обычно в ферзя. Превращение в другие фигуры используют редко: например, чтобы избежать пата.\n\n" +
            "Ещё одно особое правило — взятие на проходе: пешка может взять пешку соперника, только что сходившую на две клетки через битое поле.",
    ),
    Lesson(
        id = "stages",
        title = "Три стадии партии",
        subtitle = "Дебют, миттельшпиль и эндшпиль",
        content = "Дебют — первые ходы партии. Задачи дебюта: занять центр, быстро развить лёгкие фигуры и спрятать короля рокировкой.\n\n" +
            "Миттельшпиль — середина игры, где решаются тактические и стратегические задачи. Здесь важны активность фигур, контроль открытых линий и безопасность короля.\n\n" +
            "Эндшпиль — стадия, когда большинство фигур разменяно. В эндшпиле король становится активной фигурой, а пешки часто решают исход партии.\n\n" +
            "Совет новичку: не выводите ферзя слишком рано, не двигайте одну и ту же фигуру несколько раз без причины и не забывайте про центр.",
    ),
    Lesson(
        id = "tactics",
        title = "Тактические приёмы",
        subtitle = "Вилка, связка, двойной удар",
        content = "Вилка — ход, после которого под боем оказываются сразу две фигуры соперника. Особенно опасна вилка конём, включая короля и ферзя.\n\n" +
            "Связка — фигура не может уйти, потому что за ней стоит что-то более ценное (например, король или ферзь). Абсолютная связка — фигура прикована к королю.\n\n" +
            "Двойной удар — одновременное нападение на две цели. Часто встречается у пешек и коней.\n\n" +
            "Открытое нападение и открытый шах: уход фигуры открывает линию для другой фигуры, которая наносит удар.\n\n" +
            "Отвлечение и завлечение: жертвой вы заставляете фигуру соперника занять неудачную клетку или уйти с важной линии.",
    ),
    Lesson(
        id = "endgame",
        title = "Мат одинокому королю",
        subtitle = "Ферзь и король против короля",
        fen = "7k/8/6K1/8/8/8/8/7Q w - - 0 1",
        content = "Чтобы поставить мат одинокому королю ферзём, нужно оттеснить его к краю доски, а затем подвести своего короля.\n\n" +
            "1. Отрежьте короля соперника ферзём: держите его на краю, не давая перейти в центр.\n" +
            "2. Подведите своего короля на расстояние хода коня от короля соперника.\n" +
            "3. Когда короли стоят «друг напротив друга» через клетку, дайте мат ферзём.\n\n" +
            "Осторожно: ферзя нельзя ставить так, чтобы его можно было взять, и нельзя допускать пат. На доске — типичная позиция: чёрный король в углу, белый король рядом. Попробуйте найти мат: Фh7# или Фh8#.",
        taskUci = "h1h7",
        taskPrompt = "Мат в один ход: найдите ход ферзём.",
        taskHint = "Ферзь с h1 идёт на h7 — рядом с чёрным королём h8, под защитой своего короля g6.",
        taskWrong = "Не совсем. Нужен ход ферзём на h7: король h8 не может взять ферзя (его защищает король g6) и не может уйти — поле g8 под контролем ферзя.",
        taskRequired = true,
    ),
    Lesson(
        id = "lichess",
        title = "Lichess: задачи и TV",
        subtitle = "Как тренироваться в приложении",
        content = "Раздел «Задачи» загружает свежие позиции с сервера Lichess. В каждой задаче нужно найти лучший ход за ту сторону, которая ходит. Если ошиблись — нажмите «Повторить».\n\n" +
            "Раздел «Просмотр» (Lichess TV) показывает партии, которые прямо сейчас играются на Lichess. Выбирайте канал по контролю времени или варианту.\n\n" +
            "Раздел «Играть онлайн» позволяет найти соперника на выбранный контроль времени или вызвать конкретного игрока по имени.\n\n" +
            "В разделе «Плагины» можно подключать Lua-скрипты, расширяющие возможности приложения: свои действия, уведомления, темы доски и интеграции с API Lichess.",
    ),
    Lesson(
        id = "fork",
        title = "Практика: вилка конём",
        subtitle = "Задание на доске",
        fen = "r3k2r/ppp2ppp/4N3/8/8/8/PPP2PPP/R3K2R w KQkq - 0 1",
        content = "Вилка — это одновременное нападение одной фигуры на две цели. Конь особенно силён в вилках, потому что его удар нельзя «перекрыть» или «закрыть» пешкой.\n\n" +
            "Посмотрите на позицию: чёрный король на e8 и ладья на a8. Найдите ход конём, который нападает сразу на обе фигуры.",
        taskUci = "e6c7",
        taskPrompt = "Ход белыми: поставьте вилку на короля и ладью.",
        taskHint = "Конь с e6 идёт на c7 — оттуда он бьёт и короля e8, и ладью a8.",
        taskWrong = "Не то. Нужен ход конём, после которого под ударом окажутся две фигуры. Ищите клетку, с которой конь бьёт и короля, и ладью.",
        taskRequired = true,
    ),
    Lesson(
        id = "pin",
        title = "Практика: связка и выигрыш ферзя",
        subtitle = "Задание на доске",
        fen = "rnb1kbnr/pppp1ppp/8/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3",
        content = "Связка — приём, когда фигура не может уйти, потому что за ней стоит более ценная фигура или король.\n\n" +
            "В этой позиции после 1. e4 e5 2. Nf3 чёрные ещё не развили фигуры. Найдите ход, который сразу создаёт угрозу... Вместо этого подумайте, как белые могут просто и надёжно развиваться.",
        taskUci = "f1c4",
        taskPrompt = "Лучший развивающий ход белых — слон на c4.",
        taskHint = "Слон с f1 идёт на c4 — он бьёт по диагонали в сторону f7 и развивает фигуру.",
        taskWrong = "Ход допустим, но в уроке разбирается активное развитие слона: слон с f1 на c4. Попробуйте ещё раз.",
    ),
)

@Composable
fun LearnScreen(app: App) {
    val done by app.prefs.learnDone.collectAsState()
    val lastId by app.prefs.learnLast.collectAsState()
    var expandedId by remember { mutableStateOf<String?>(null) }
    val showCoords by app.prefs.showCoords.collectAsState()
    val pieceSet by app.prefs.pieceSet.collectAsState()
    val boardTexture by app.prefs.boardTexture.collectAsState()
    val palette = LocalBoardPalette.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Обучение", color = HighChessColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Medium)
                Text("Правила игры и базовые приёмы", color = HighChessColors.Muted, fontSize = 12.sp)
            }
            Surface(
                color = HighChessColors.Surface,
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(
                    "Пройдено ${done.size} из ${LESSONS.size}",
                    color = HighChessColors.Primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }

        if (done.isNotEmpty() && done.size < LESSONS.size) {
            val next = LESSONS.firstOrNull { it.id !in done } ?: LESSONS.first()
            val lastTitle = LESSONS.firstOrNull { it.id == lastId }?.title
            Surface(
                color = HighChessColors.Surface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .clickable {
                        app.prefs.setLearnLast(next.id)
                        expandedId = next.id
                    },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Продолжить обучение", color = HighChessColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (lastTitle != null) "Последний урок: $lastTitle" else "Следующий урок: ${next.title}",
                            color = HighChessColors.Muted,
                            fontSize = 12.sp,
                        )
                    }
                    Text("→", color = HighChessColors.Primary, fontSize = 18.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        Column(modifier = Modifier.padding(horizontal = 14.dp)) {
            for ((index, lesson) in LESSONS.withIndex()) {
                val expanded = expandedId == lesson.id
                val isDone = lesson.id in done
                Surface(
                    color = HighChessColors.Surface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            expandedId = if (expanded) null else lesson.id
                            app.prefs.setLearnLast(lesson.id)
                        },
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .background(if (isDone) HighChessColors.Success else HighChessColors.Brown, RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isDone) {
                                    Icon(Icons.Filled.CheckCircle, contentDescription = "Пройден", tint = HighChessColors.Text, modifier = Modifier.size(20.dp))
                                } else {
                                    Text("${index + 1}", color = HighChessColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(lesson.title, color = HighChessColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                                Text(lesson.subtitle, color = HighChessColors.Muted, fontSize = 12.sp)
                            }
                            Icon(
                                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null,
                                tint = HighChessColors.Muted,
                            )
                        }
                        if (expanded) {
                            Spacer(Modifier.height(10.dp))
                            if (lesson.taskUci != null && lesson.fen != null) {
                                LessonTask(
                                    app = app,
                                    lesson = lesson,
                                    palette = palette,
                                    pieceSet = pieceSet,
                                    texture = boardTexture,
                                    showCoords = showCoords,
                                    alreadyDone = isDone,
                                    onSolved = {
                                        app.sounds.play(Sfx.End, app.prefs.soundVolume.value / 100f)
                                        app.plugins.dispatch("puzzle.solved", mapOf("lesson" to lesson.id, "source" to "learn"))
                                    },
                                    onWrong = {
                                        app.sounds.play(Sfx.Check, app.prefs.soundVolume.value / 100f)
                                    },
                                )
                            } else if (lesson.fen != null) {
                                ChessBoard(
                                    fen = lesson.fen,
                                    modifier = Modifier.fillMaxWidth(),
                                    orientation = "white",
                                    lastMove = lesson.lastMove,
                                    showCoords = showCoords,
                                    interactive = false,
                                    palette = palette,
                                    pieceSet = pieceSet,
                                    texture = boardTexture,
                                )
                                Spacer(Modifier.height(10.dp))
                                if (!isDone) {
                                    Text(
                                        "Прочитали урок? Отметьте его как пройденный.",
                                        color = HighChessColors.Muted,
                                        fontSize = 12.sp,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    PillButton(
                                        "Отметить пройденным",
                                        onClick = { app.prefs.markLessonDone(lesson.id) },
                                        kind = PillKind.Brown,
                                    )
                                }
                            } else if (!isDone) {
                                PillButton(
                                    "Отметить пройденным",
                                    onClick = { app.prefs.markLessonDone(lesson.id) },
                                    kind = PillKind.Brown,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                lesson.content,
                                color = HighChessColors.Text.copy(alpha = 0.9f),
                                fontSize = 14.sp,
                                lineHeight = 21.sp,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun LessonTask(
    app: App,
    lesson: Lesson,
    palette: com.zetro.highchess.core.BoardPalette,
    pieceSet: String,
    texture: String,
    showCoords: Boolean,
    alreadyDone: Boolean,
    onSolved: () -> Unit,
    onWrong: () -> Unit,
) {
    val startFen = lesson.fen ?: return
    val taskUci = lesson.taskUci ?: return
    var fenNow by remember(lesson.id) { mutableStateOf(startFen) }
    var selected by remember(lesson.id) { mutableStateOf<String?>(null) }
    var legal by remember(lesson.id) { mutableStateOf<Set<String>>(emptySet()) }
    var status by remember(lesson.id) { mutableStateOf(if (alreadyDone) "solved" else "idle") }
    var feedback by remember(lesson.id) { mutableStateOf<String?>(null) }
    var hintShown by remember(lesson.id) { mutableStateOf(false) }
    var moves by remember(lesson.id) { mutableStateOf(0) }

    val side = ChessUtil.sideToMove(startFen)

    fun reset() {
        fenNow = startFen
        selected = null
        legal = emptySet()
        status = if (alreadyDone) "solved" else "idle"
        feedback = null
        moves = 0
    }

    fun selectSquare(sq: String) {
        val piece = ChessUtil.pieceAt(fenNow, sq)
        val mine = piece != null && ((side == "white") == piece.isUpperCase())
        if (mine) {
            selected = sq
            legal = ChessUtil.legalMoves(fenNow)
                .filter { it.startsWith(sq) && it.length >= 4 }
                .map { it.substring(2, 4) }
                .toSet()
        } else {
            selected = null
            legal = emptySet()
        }
    }

    fun onSquareTap(sq: String) {
        if (status == "solved") return
        val sel = selected
        if (sel == null) {
            selectSquare(sq)
            return
        }
        if (sq == sel) {
            selected = null
            legal = emptySet()
            return
        }
        val candidates = ChessUtil.legalMoves(fenNow).filter { it.startsWith(sel) && it.substring(2, 4) == sq }
        if (candidates.isEmpty()) {
            selectSquare(sq)
            return
        }
        val move = candidates.firstOrNull { it.length == 4 } ?: candidates.first()
        moves += 1
        if (move == taskUci) {
            fenNow = ChessUtil.applyMove(fenNow, move) ?: fenNow
            selected = null
            legal = emptySet()
            status = "solved"
            feedback = null
            app.prefs.markLessonDone(lesson.id)
            onSolved()
        } else {
            // Показываем ошибочный ход на доске и объясняем, почему он не подходит.
            fenNow = ChessUtil.applyMove(fenNow, move) ?: fenNow
            selected = null
            legal = emptySet()
            status = "wrong"
            feedback = lesson.taskWrong ?: "Не совсем. Попробуйте другой ход."
            if (moves >= 3 && !hintShown) {
                hintShown = true
                feedback = (feedback ?: "") + "\n\nПодсказка: ${lesson.taskHint ?: "попробуйте ещё раз"}"
            }
            onWrong()
        }
    }

    Surface(
        color = HighChessColors.SurfaceHigh,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                lesson.taskPrompt ?: "Задание на доске",
                color = HighChessColors.Text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(8.dp))
            ChessBoard(
                fen = fenNow,
                modifier = Modifier.fillMaxWidth(),
                orientation = side,
                lastMove = null,
                selected = selected,
                legalTargets = legal,
                checkSquare = remember(fenNow) { ChessUtil.checkSquare(fenNow) },
                showCoords = showCoords,
                interactive = status == "idle" || status == "wrong" && moves < 1,
                palette = palette,
                pieceSet = pieceSet,
                texture = texture,
                canDrag = { sq ->
                    if (status == "solved") false else {
                        val piece = ChessUtil.pieceAt(fenNow, sq)
                        piece != null && ((side == "white") == piece.isUpperCase())
                    }
                },
                onSquareTap = { onSquareTap(it) },
            )
            Spacer(Modifier.height(8.dp))
            when (status) {
                "solved" -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = HighChessColors.Success, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Верно! Урок зачтён.", color = HighChessColors.Success, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                "wrong" -> {
                    Text(feedback ?: "Не совсем.", color = HighChessColors.Error, fontSize = 13.sp, lineHeight = 18.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton("Попробовать снова", onClick = { reset() }, kind = PillKind.Brown)
                        if (!hintShown) {
                            PillButton("Подсказка", onClick = { hintShown = true }, kind = PillKind.Surface)
                        }
                    }
                    if (hintShown && lesson.taskHint != null && !(feedback ?: "").contains("Подсказка")) {
                        Spacer(Modifier.height(6.dp))
                        Text("Подсказка: ${lesson.taskHint}", color = HighChessColors.Primary, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                }
                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Ход совершается нажатием или перетаскиванием фигуры.",
                            color = HighChessColors.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { reset() }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Сбросить", tint = HighChessColors.Muted)
                        }
                        IconButton(onClick = { hintShown = !hintShown }) {
                            Icon(Icons.Filled.Lightbulb, contentDescription = "Подсказка", tint = if (hintShown) HighChessColors.Primary else HighChessColors.Muted)
                        }
                    }
                    if (hintShown) {
                        Spacer(Modifier.height(4.dp))
                        Text("Подсказка: ${lesson.taskHint ?: "попробуйте ещё раз"}", color = HighChessColors.Primary, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
}
