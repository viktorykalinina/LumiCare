package app.lumicare

import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable

@Serializable
enum class Brushing(val label: String, val starKey: String) {
    MORNING("Утром", "TEETH"), EVENING("Вечером", "TEETH_PM")
}

fun brushLabel(done: Set<Brushing>) = when {
    done.size == 2 -> "Утром и вечером · 2 из 2"
    done.isEmpty() -> "Утро и вечер"
    else -> done.first().label + " · 1 из 2"
}

@Composable
fun BrushDialog(done:Set<Brushing>, close:()->Unit, toggle:(Brushing)->Unit) {
    Popup("Чистка зубов",close) {
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Brushing.entries.forEach { moment ->
                Surface(checked=moment in done,onCheckedChange={toggle(moment)},modifier=Modifier.weight(1f),shape=round,
                    color=if(moment==Brushing.MORNING) rose else lilac) {
                    Column(Modifier.padding(8.dp), horizontalAlignment=Alignment.CenterHorizontally) {
                        KidPicture(moment.name,Modifier.size(74.dp))
                        Text(moment.label)
                        Checkbox(checked=moment in done,onCheckedChange=null)
                    }
                }
            }
        }
        Primary("Готово", onClick=close)
    }
}
