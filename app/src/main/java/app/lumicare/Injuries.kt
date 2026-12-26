package app.lumicare

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.serialization.Serializable

enum class Line(val area: String, val phone: String, val details: String) {
    RUSSIA("Россия", "8 800 7000 600", "Телефон доверия для женщин, пострадавших от насилия."),
    VIETNAM("Вьетнам", "117", "Государственная служба помощи при насилии в семье. Может подключать местные службы."),
    KAZAKHSTAN("Казахстан", "111", "Помощь по вопросам семьи и защиты прав женщин и детей. Звонки могут записываться."),
    USA("США", "1 800 799 7233", "National Domestic Violence Hotline. Помощь при насилии в отношениях."),
    ENGLAND("Англия", "0808 2000 247", "Refuge. Линия помощи женщинам."),
    WALES("Уэльс", "0808 80 10 800", "Live Fear Free. Помощь при насилии."),
    SCOTLAND("Шотландия", "0800 027 1234", "Помощь при насилии дома и принуждении к браку."),
    NI("Северная Ирландия", "0808 802 1414", "Линия помощи при домашнем и сексуальном насилии.")
}

@Serializable
enum class Hurt(val label:String) {
    BRUISE("Ушиб"), WOUND("Ранка"), VIOLENCE("Меня ударили")
}

// Отдельный локальный файл. Совпадение двух дат не дает основания делать выводы о причине ушиба.
@Serializable
data class InjuryLog(
    val records:Map<String,Hurt> = emptyMap(),
    val line:Line? = null,
    val allowTip:Boolean=false,
    val visible:Boolean=true
) {
    fun record(date:LocalDate, injury:Hurt?): InjuryLog {
        val key=date.toString()
        val next = if (injury==null) records-key else records+(key to injury)
        return copy(records=next.filterKeys { it>date.minusDays(30).toString() })
    }
    fun message(date:LocalDate):String? {
        if(!allowTip || line==null || records[date.toString()]!=Hurt.VIOLENCE) return null
        val twoDates=records.count { (key,value) ->
            value==Hurt.VIOLENCE && key<=date.toString() && key>date.minusDays(30).toString()
        } >= 2
        return if(twoDates) "Если удобно, можно поговорить · ${line.phone}" else null
    }
}

@Composable
internal fun InjuryPanel(model:CareModel,close:()->Unit) {
    val log=model.injuries
    val date=model.date
    var injury by remember { mutableStateOf(log.records[date.toString()]) }
    var line by remember { mutableStateOf(log.line) }
    var tips by remember { mutableStateOf(log.allowTip) }
    var show by remember { mutableStateOf(log.visible) }
    var help by remember { mutableStateOf(injury==Hurt.VIOLENCE || log.line!=null) }
    var discard by remember { mutableStateOf(false) }
    val reminder by Reminders.settings.collectAsState()
    Dialog(onDismissRequest=close,properties=DialogProperties(
        securePolicy=SecureFlagPolicy.SecureOn,usePlatformDefaultWidth=false)) {
        Surface(Modifier.padding(16.dp).widthIn(max=520.dp).fillMaxWidth(),shape=round) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Heading("Поддержка",Modifier.weight(1f))
                    IconButton(close) {Icon(Icons.Rounded.Close,"Закрыть")}
                }
                Small("Отметки остаются на телефоне. При непосредственной опасности обратись в местную экстренную службу, как только это будет безопасно.")
                for (kind in Hurt.entries) {
                    Check(kind.label,injury==kind) {
                        injury=if(kind==injury) null else kind
                        if(injury==Hurt.VIOLENCE) help=true
                    }
                }
                if(injury!=null) {
                    Small("После травмы обсуди самочувствие с врачом. При потере сознания, судорогах или кровотечении, которое не останавливается, срочно вызови экстренную помощь.")
                    Check("Показать на питомце",show) {show=!show}
                }
                if(injury==Hurt.VIOLENCE) Text("В случившемся нет твоей вины. Если можешь, перейди в безопасное место и свяжись с тем, кому доверяешь.")
                TextButton({help=!help}) { Text(if(help) "Скрыть контакты" else "Номера помощи") }
                if (help) {
                    Small("Выбери регион вручную. Линии работают круглосуточно. Вызов может остаться в журнале. Если телефон проверяют, воспользуйся безопасным устройством.")
                    for (region in Line.entries) {
                        TextButton({ line=region;tips=false }) {
                            Text(region.area+" · "+region.phone,Modifier.weight(1f))
                            if (region==line) Icon(Icons.Rounded.Check,"Выбрано")
                        }
                        if(region==line) Small(region.details)
                    }
                    if(line!=null) {
                        Check("Можно присылать номер в тихом уведомлении",tips){tips=!tips}
                        Small("После отметок «Меня ударили» в два разных дня за 30 дней. Не чаще раза в неделю. Номер может быть виден в истории уведомлений и на разблокированном устройстве.")
                        if (tips && reminder.plan?.tips!=true) Small("Для доставки включи «Важные подсказки» в настройках.")
                    }
                }
                Primary("Сохранить",model.injuryReady) {
                    model.saveInjuries(log.record(date,injury).copy(line=line,allowTip=tips,visible=show))
                    close()
                }
                if (log.records.isNotEmpty() || log.line!=null) TextButton({
                    if(discard) {model.saveInjuries(InjuryLog());close()} else discard=true
                }) {Text(if(discard) "Подтвердить удаление всех отметок травм" else "Удалить все отметки травм и номер")}
            }
        }
    }
}
