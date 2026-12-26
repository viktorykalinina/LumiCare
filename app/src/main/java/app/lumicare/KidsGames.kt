package app.lumicare

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.random.Random

internal enum class KidsGame(val title: String, val symbol: String, val prompt: String) {
    MATCH("Найди пару", "🐻", "Найди такую же картинку"),
    COUNT("Сосчитай", "🍓", "Где столько же картинок?"),
    SEQUENCE("Что дальше?", "🦋", "Продолжи узор"),
    STAR("Найди звезду", "⭐", "Покажи звездочку")
}

internal const val KID_ROUNDS = 3
internal data class KidsPuzzle(
    val sample: List<String>,
    val choices: List<List<String>>,
    val answer: Int
)

private val fruit = listOf("🍓", "🍌", "🍎", "🥕", "🍊")
private val animals = listOf("🐰", "🐱", "🦊", "🐝", "🐼", "🐥", "🐟", "🐢", "🐻", "🦋")

// Один набор из трех заданий для каждой игры на дату. Выход из игры не меняет задания.
internal fun kidsPuzzle(game: KidsGame, date: LocalDate, step: Int): KidsPuzzle {
    require(step in 0 until KID_ROUNDS)
    val random = Random(date.toEpochDay() * 19 + step + game.ordinal * KID_ROUNDS)
    val icons = animals.shuffled(random)
    val count = if (game == KidsGame.STAR) 6 else 3
    val answer = Math.floorMod(date.toEpochDay() + game.ordinal + step * 2L, count.toLong()).toInt()
    return when (game) {
        KidsGame.MATCH -> KidsPuzzle(
            listOf(icons[answer]), icons.take(3).map { listOf(it) }, answer
        )
        KidsGame.COUNT -> KidsPuzzle(
            List(answer + 1) { fruit[step] }, List(3) { index -> List(index + 1) { icons.first() } }, answer
        )
        KidsGame.SEQUENCE -> {
            val a = icons[0]
            val b = icons[1]
            val pattern = when (step) {
                0 -> listOf(a, b, a, b)
                1 -> listOf(b, a, b, a, b)
                else -> listOf(b, b, a, b, b)
            }
            val choices = mutableListOf(b, icons[2]).apply { add(answer, a) }
            KidsPuzzle(pattern, choices.map { listOf(it) }, answer)
        }
        KidsGame.STAR -> KidsPuzzle(
            listOf("⭐"), List(count) { listOf(if (it == answer) "⭐" else "🌻") }, answer
        )
    }
}

@Composable
internal fun KidsGames(
    day: KidsDay, date: LocalDate, today: Boolean, close: () -> Unit, save: ((KidsDay) -> KidsDay) -> Unit
) {
    var active by rememberSaveable { mutableStateOf<KidsGame?>(null) }
    var step by rememberSaveable { mutableIntStateOf(0) }
    var hint by rememberSaveable { mutableStateOf(false) }
    val game = active
    val finished = step >= KID_ROUNDS
    val played = KidTask.PLAY.name in day.checked
    Popup(when {
        finished -> "Здорово получилось!"
        game != null -> game.title
        else -> "Игры"
    }, close) {
        when {
            finished -> {
                KidPicture("PLAY", Modifier.align(Alignment.CenterHorizontally).size(96.dp))
                Text("Все три задания готовы! Давай потянемся и немного отдохнем.")
            }
            game == null -> {
                if (today) {
                    val allDone = KidsGame.entries.all { it.name in day.completedGames }
                    if (allDone) {
                        KidPicture("PLAY", Modifier.align(Alignment.CenterHorizontally).size(96.dp))
                        Text("На сегодня все! Можно порисовать или придумать игру вместе со взрослым.")
                    } else {
                        Text("В каждой игре три картинки. Играть можно в своем темпе.")
                        for ((index, item) in KidsGame.entries.withIndex()) {
                            val done = item.name in day.completedGames
                            val tone = listOf(lilac, rose, sage, azure)[index]
                            Surface(onClick = { active = item }, enabled = !done, color = if (done) paper else tone,
                                modifier = Modifier.fillMaxWidth(), shape = round) {
                                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    PictureSymbol(item.symbol, null, size = 36)
                                    Text(item.title, Modifier.weight(1f), color = forest, fontWeight = FontWeight.Bold)
                                    if (done) Icon(Icons.Rounded.CheckCircle, "Готово", tint = pine)
                                }
                            }
                        }
                    }
                }
                OutlinedButton(onClick = {
                    save { if ((KidTask.PLAY.name in it.checked) == played) it.toggle(KidTask.PLAY.name) else it }
                    close()
                }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Icon(if (played) Icons.Rounded.Check else Icons.Rounded.Add, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (played) "Убрать отметку об игре" else "Отметить игру без экрана")
                }
            }
            else -> {
                val currentStep = step
                val puzzle = remember(game, date, currentStep) { kidsPuzzle(game, date, currentStep) }
                Row(Modifier.fillMaxWidth().clearAndSetSemantics {
                    contentDescription = "Картинка ${step + 1} из $KID_ROUNDS"
                    liveRegion = LiveRegionMode.Polite
                }, horizontalArrangement = Arrangement.Center) {
                    repeat(KID_ROUNDS) { i ->
                        Icon(if (i < step) Icons.Rounded.CheckCircle else Icons.Rounded.Circle, null,
                            Modifier.padding(horizontal = 4.dp).size(18.dp),
                            tint = when { i < step -> pine; i == step -> forest; else -> Color(0xFFABBCB5) })
                    }
                }
                Text(game.prompt, fontWeight = FontWeight.Bold, color = forest)
                Surface(color = lilac, shape = round, modifier = Modifier.fillMaxWidth()) {
                    PictureGroup(puzzle.sample, if (game == KidsGame.SEQUENCE) 25 else 41,
                        missing = game == KidsGame.SEQUENCE)
                }
                val columns = if (game == KidsGame.COUNT) 1 else 3
                puzzle.choices.indices.chunked(columns).forEach { line ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (index in line) {
                            val marked = hint && index == puzzle.answer
                            Surface(onClick = {
                                if (step == currentStep && index != puzzle.answer) hint = true
                                else if (active == game && step == currentStep) {
                                    hint = false
                                    step++
                                    if (step == KID_ROUNDS) save { it.finishGame(game) }
                                }
                            }, color = if (marked) sage else paper, shape = round,
                                border = when {
                                    marked -> BorderStroke(3.dp, pine)
                                    LocalContrast.current -> BorderStroke(1.dp, Color.Black)
                                    else -> null
                                },
                                modifier = Modifier.weight(1f).semantics {
                                    if (marked) stateDescription = "Подсказка"
                                }) {
                                PictureGroup(puzzle.choices[index], 34)
                            }
                        }
                    }
                }
                if (hint) Text("Подсказка в рамке", color = pine,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
        Button(onClick = close, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Icon(Icons.Rounded.Home, null)
            Spacer(Modifier.width(8.dp))
            Text("На полянку")
        }
    }
}

@Composable
private fun PictureGroup(symbols: List<String>, size: Int, missing: Boolean = false) {
    val title = if (symbols.size > 1 && symbols.distinct().size == 1)
        goalIconTitle(symbols.first()) + ", количество " + symbols.size
    else symbols.joinToString(", ") { goalIconTitle(it) }
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(vertical = 8.dp)
        .clearAndSetSemantics { contentDescription = title + if (missing) ", что дальше?" else "" },
        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        for (symbol in symbols) PictureSymbol(symbol, null, size = size)
        if (missing) Text("?", fontWeight = FontWeight.Bold, color = forest)
    }
}
