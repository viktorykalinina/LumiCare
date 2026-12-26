package app.lumicare

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// В дневнике хранится сам символ. Порядок категорий на старые записи не влияет.
private data class GoalGroup(val label: String, val pictures: Map<String, String>)
private val groups = listOf(
    GoalGroup("Увлечения", linkedMapOf(
        "🎨" to "Краски", "🎵" to "Музыка", "🎹" to "Пианино", "🎸" to "Гитара",
        "🎤" to "Пение", "🎭" to "Театр", "💃" to "Танцы", "📷" to "Фото",
        "🧩" to "Пазл", "🧸" to "Игрушки", "🧶" to "Вязание", "🎬" to "Кино"
    )),
    GoalGroup("Забота о себе", linkedMapOf(
        "🛁" to "Ванна", "🚿" to "Душ", "🧼" to "Мыло", "🦷" to "Зубы",
        "🛏️" to "Кровать", "🌙" to "Сон", "☀️" to "Подъем", "🧘" to "Медитация",
        "❤️" to "Здоровье", "👓" to "Очки", "🧴" to "Крем", "💇" to "Прическа"
    )),
    GoalGroup("Учеба и планы", linkedMapOf(
        "📚" to "Книги", "✏️" to "Карандаш", "📓" to "Дневник", "🎒" to "Рюкзак",
        "🔬" to "Опыты", "💻" to "Компьютер", "💡" to "Идеи", "📝" to "Записи",
        "📅" to "Календарь", "🎯" to "Цель", "💬" to "Общение", "🔢" to "Счет"
    )),
    GoalGroup("Движение", linkedMapOf(
        "⚽" to "Футбол", "🏀" to "Баскетбол", "🎾" to "Теннис", "🏓" to "Пинг-понг",
        "👟" to "Кроссовки", "🚶" to "Прогулка", "🏃" to "Бег", "🚲" to "Велосипед",
        "🏊" to "Плавание", "🛹" to "Скейтборд", "🏸" to "Бадминтон", "🎿" to "Лыжи"
    )),
    GoalGroup("Дом", linkedMapOf(
        "🏠" to "Дом", "🧹" to "Уборка", "🧺" to "Стирка", "🧽" to "Губка",
        "👕" to "Футболка", "🧦" to "Носки", "👖" to "Брюки", "🧥" to "Куртка",
        "🛒" to "Покупки", "🔧" to "Ремонт", "🍽️" to "Посуда", "🍳" to "Готовка"
    )),
    GoalGroup("Еда и напитки", linkedMapOf(
        "🍎" to "Яблоко", "🥕" to "Морковь", "🍌" to "Банан", "🍓" to "Клубника",
        "🥗" to "Салат", "🍲" to "Суп", "🥣" to "Каша", "🍞" to "Хлеб",
        "💧" to "Вода", "🥛" to "Молоко", "🍵" to "Чай", "🍊" to "Апельсин"
    )),
    GoalGroup("Природа", linkedMapOf(
        "🌻" to "Подсолнух", "🌱" to "Росток", "🌳" to "Дерево", "🌷" to "Тюльпан",
        "🌈" to "Радуга", "⭐" to "Звезда", "❄️" to "Снежинка", "🍂" to "Листья",
        "🌊" to "Море", "⛺" to "Поход", "⛰️" to "Горы", "☁️" to "Облако"
    )),
    GoalGroup("Животные", linkedMapOf(
        "🐶" to "Собака", "🐱" to "Кошка", "🐰" to "Заяц", "🦊" to "Лиса",
        "🐻" to "Медведь", "🐼" to "Панда", "🦋" to "Бабочка", "🐦" to "Птица",
        "🐟" to "Рыбка", "🐢" to "Черепаха", "🐥" to "Цыпленок", "🐝" to "Пчела"
    ))
)

internal val goalIcons: Map<String, String> = groups.flatMap { it.pictures.toList() }.toMap()
internal fun goalIconTitle(icon: String): String = goalIcons[icon] ?: "Картинка"

@Composable
internal fun GoalIcon(icon: String, modifier: Modifier = Modifier) {
    PictureSymbol(icon, goalIconTitle(icon), modifier, 32)
}

// Размер рисунка задается в dp, как у векторных иконок. Подписи масштабируются отдельно.
@Composable
internal fun PictureSymbol(symbol: String, alt: String?, modifier: Modifier = Modifier, size: Int = 30) {
    val density = LocalDensity.current
    Text(symbol, fontSize = with(density) { size.dp.toSp() },
        lineHeight = with(density) { (size + 8).dp.toSp() }, maxLines = 1,
        modifier = modifier.clearAndSetSemantics { if (alt != null) contentDescription = alt })
}

@Composable
internal fun GoalIconPicker(selected: String, select: (String) -> Unit) {
    var group by rememberSaveable {
        mutableIntStateOf(groups.indexOfFirst { selected in it.pictures }.coerceAtLeast(0))
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (selected.isNotEmpty()) PictureSymbol(selected, null)
            Text(if (selected.isEmpty()) "Выбери картинку" else "Выбрано · " + goalIconTitle(selected),
                color = forest, fontWeight = FontWeight.Bold)
        }
        val groupNames = groups.associate { it.pictures.keys.first() to it.label }
        PictureOptions(groupNames, groups[group].pictures.keys.first(), true) { symbol ->
            group = groups.indexOfFirst { symbol in it.pictures }
        }
        Text(groups[group].label, fontWeight = FontWeight.Bold, color = forest)
        PictureOptions(groups[group].pictures, selected, false, select)
    }
}

@Composable
private fun PictureOptions(
    choices: Map<String, String>, active: String, category: Boolean, choose: (String) -> Unit
) {
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        for (line in choices.entries.chunked(4)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                for ((symbol, label) in line) {
                    val chosen = symbol == active
                    Surface(selected = chosen, onClick = { choose(symbol) },
                        modifier = Modifier.weight(1f).heightIn(min = if (category) 48.dp else 56.dp),
                        color = when {
                            chosen -> sage
                            category -> lilac
                            else -> paper
                        },
                        shape = RoundedCornerShape(if (category) 24.dp else 15.dp),
                        border = when {
                            chosen -> BorderStroke(2.dp, pine)
                            LocalContrast.current -> BorderStroke(1.dp, Color.Black)
                            else -> null
                        }) {
                        Box(contentAlignment = Alignment.Center) {
                            PictureSymbol(symbol, if (category) "Раздел $label" else label,
                                size = if (category) 23 else 31)
                        }
                    }
                }
            }
        }
    }
}
