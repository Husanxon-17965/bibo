package uz.bibo.demo

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private enum class OnboardingStep { Welcome, Register, Card, TurnOn }

@Composable
fun Onboarding(onDone: () -> Unit) {
    var step by rememberSaveable { mutableStateOf(OnboardingStep.Welcome) }
    BackHandler(enabled = step != OnboardingStep.Welcome) {
        step = OnboardingStep.entries[step.ordinal - 1]
    }
    when (step) {
        OnboardingStep.Welcome -> WelcomeStep { step = OnboardingStep.Register }
        OnboardingStep.Register -> RegisterStep { step = OnboardingStep.Card }
        OnboardingStep.Card -> CardStep { step = OnboardingStep.TurnOn }
        OnboardingStep.TurnOn -> TurnOnStep(onDone)
    }
}

@Composable
private fun StepColumn(stepLabel: String?, title: String, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (stepLabel != null) Text(stepLabel, color = brandText(), fontWeight = FontWeight.SemiBold)
        Text(title, fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp)
        content()
    }
}

@Composable
fun LogoMark(size: Int = 56) {
    Box(
        Modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size / 3).dp))
            .background(BrandColors.Purple),
        contentAlignment = Alignment.Center,
    ) {
        Text("B", color = Color.White, fontSize = (size / 2).sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun WelcomeStep(onNext: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(32.dp))
        LogoMark()
        Text("BIBO by Uzum", color = brandText(), fontWeight = FontWeight.SemiBold)
        Text("Pay for the bus without reaching the validator.", fontSize = 32.sp, fontWeight = FontWeight.Bold, lineHeight = 38.sp)
        Text(
            "When the doors close, your phone hears the bus and asks you to pay with one tap on a notification. No need to open the app.",
            color = muted(), fontSize = 17.sp,
        )
        Spacer(Modifier.weight(1f))
        PrimaryButton("Get started", onNext)
    }
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    keyboard: KeyboardType = KeyboardType.Text,
    prefix: String? = null,
    error: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        prefix = if (prefix != null) ({ Text(prefix) }) else null,
        isError = error != null,
        supportingText = if (error != null) ({ Text(error) }) else null,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun RegisterStep(onNext: () -> Unit) {
    val store = rememberStore()
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var codeSent by rememberSaveable { mutableStateOf(false) }
    var code by rememberSaveable { mutableStateOf("") }
    var codeError by rememberSaveable { mutableStateOf<String?>(null) }

    StepColumn("Step 1 of 3", "Create your account") {
        Field(name, { name = it }, "Your name")
        Field(
            phone, { phone = it.filter(Char::isDigit).take(9); codeSent = false },
            "Phone number", KeyboardType.Phone, prefix = "+998 ",
        )
        if (!codeSent) {
            PrimaryButton("Send code", { codeSent = true }, enabled = name.isNotBlank() && phone.length == 9)
        } else {
            Panel(color = MaterialTheme.colorScheme.secondaryContainer) {
                Text("Demo code: 1234", fontWeight = FontWeight.Bold, color = brandText(), fontSize = 18.sp)
                Text("This is a demo. No SMS is sent.", color = muted(), fontSize = 13.sp)
            }
            Field(code, { code = it.filter(Char::isDigit).take(4); codeError = null }, "SMS code", KeyboardType.NumberPassword, error = codeError)
            PrimaryButton("Continue", {
                if (code == "1234") {
                    store.name = name.trim()
                    store.phone = phone
                    onNext()
                } else {
                    codeError = "Wrong code. Use 1234."
                }
            }, enabled = code.length == 4)
        }
    }
}

/** Keeps the cursor at the end while we insert spaces or a slash. */
private fun formatted(text: String) = TextFieldValue(text, TextRange(text.length))

@Composable
private fun CardStep(onNext: () -> Unit) {
    val store = rememberStore()
    var number by remember { mutableStateOf(TextFieldValue("")) }
    var expiry by remember { mutableStateOf(TextFieldValue("")) }
    var holder by rememberSaveable { mutableStateOf("") }
    var tried by rememberSaveable { mutableStateOf(false) }

    val digits = number.text.filter(Char::isDigit)
    val expDigits = expiry.text.filter(Char::isDigit)
    val month = expDigits.take(2).toIntOrNull() ?: 0
    val numberOk = digits.length == 16
    val expiryOk = expDigits.length == 4 && month in 1..12
    val holderOk = holder.isNotBlank()

    StepColumn("Step 2 of 3", "Add a card") {
        Panel(color = MaterialTheme.colorScheme.secondaryContainer) {
            Text("Demo, no real money", fontWeight = FontWeight.Bold, color = brandText())
            Text("Type any 16 digits. Only the last 4 are saved on this phone.", color = muted(), fontSize = 13.sp)
        }
        OutlinedTextField(
            value = number,
            onValueChange = { v ->
                val d = v.text.filter(Char::isDigit).take(16)
                number = formatted(d.chunked(4).joinToString(" "))
            },
            label = { Text("Card number") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isError = tried && !numberOk,
            supportingText = if (tried && !numberOk) ({ Text("Enter 16 digits") }) else null,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = expiry,
            onValueChange = { v ->
                val d = v.text.filter(Char::isDigit).take(4)
                expiry = formatted(if (d.length > 2) d.take(2) + "/" + d.drop(2) else d)
            },
            label = { Text("Expiry (MM/YY)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isError = tried && !expiryOk,
            supportingText = if (tried && !expiryOk) ({ Text("Enter a month and year, like 08/29") }) else null,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Field(holder, { holder = it }, "Name on card", error = if (tried && !holderOk) "Enter the name on the card" else null)
        PrimaryButton("Save card", {
            tried = true
            if (numberOk && expiryOk && holderOk) {
                store.cardLast4 = digits.takeLast(4)
                store.cardExpiry = expiry.text
                store.cardName = holder.trim()
                store.balance = 48_000
                AppState.changed()
                onNext()
            }
        })
    }
}

@Composable
private fun TurnOnStep(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val store = rememberStore()
    val finish = {
        store.onboarded = true
        AppState.changed()
        onDone()
    }
    val start = rememberBiboStarter(onStarted = {
        if (!batteryUnrestricted(ctx)) openBatterySettings(ctx)
        finish()
    })

    StepColumn("Step 3 of 3", "Turn on BIBO") {
        Text(
            "Your phone listens for the bus signal only while BIBO is on. It never records or saves audio.",
            fontSize = 17.sp,
        )
        Panel {
            PermissionLine("1", "Microphone", "To hear the inaudible signal the bus plays when its doors close.")
            PermissionLine("2", "Notifications", "To ask \"Pay for this ride?\" at the top of your screen.")
            PermissionLine("3", "Location", "So the mic turns on only at bus stops. Your location stays on this phone.")
            PermissionLine("4", "Physical activity", "To notice when you get off the bus.")
            PermissionLine("5", "Background activity", "So BIBO keeps working with the screen off.")
        }
        Text(
            "On Xiaomi, Samsung, Honor and some other phones, also open Settings > Apps > BIBO > Battery and choose \"No restrictions\".",
            color = muted(), fontSize = 13.sp,
        )
        AppState.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        PrimaryButton("Turn on BIBO", start)
        TextButton(onClick = finish, modifier = Modifier.fillMaxWidth()) { Text("Not now", color = brandText()) }
    }
}

@Composable
private fun PermissionLine(num: String, title: String, text: String) {
    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) { Text(num, color = brandText(), fontWeight = FontWeight.Bold) }
        Column {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(text, color = muted(), fontSize = 14.sp)
        }
    }
}
