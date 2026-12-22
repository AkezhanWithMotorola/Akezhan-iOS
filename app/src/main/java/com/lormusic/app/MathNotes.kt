package com.lormusic.app

import com.lormusic.app.ui.components.BlurredDialog as Dialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun mathNotesTitle() = beta190Text("Шпоры для матеши", "Math cheat sheet", "Шпаргалка з математики", "Mathe-Spickzettel", "Ściąga z matematyki")

private val formulas = listOf(
    "(a ± b)² = a² ± 2ab + b²" to """(a \pm b)^2 = a^2 \pm 2ab + b^2""",
    "a² − b² = (a − b)(a + b)" to """a^2-b^2=(a-b)(a+b)""",
    "D = b² − 4ac" to """D = b^2 - 4ac""",
    "x₁,₂ = (−b ± √D) / (2a)" to """x_{1,2}=\frac{-b\pm\sqrt{D}}{2a},\quad a\ne 0""",
    "aₙ = a₁ + (n − 1)d" to """a_n=a_1+(n-1)d""",
    "Sₙ = n(a₁ + aₙ) / 2" to """S_n=\frac{n(a_1+a_n)}{2}""",
    "bₙ = b₁qⁿ⁻¹" to """b_n=b_1q^{n-1}""",
    "c² = a² + b²" to """c^2=a^2+b^2""",
    "S = ah / 2" to """S=\frac{ah}{2}""",
    "S = πr², C = 2πr" to """S=\pi r^2,\quad C=2\pi r""",
    "sin² x + cos² x = 1" to """\sin^2 x+\cos^2 x=1""",
    "sin(a + b) = sin a cos b + cos a sin b" to """\sin(a+b)=\sin a\cos b+\cos a\sin b""",
    "logₐ(xy) = logₐ x + logₐ y" to """\log_a(xy)=\log_a x+\log_a y""",
    "(xⁿ)′ = nxⁿ⁻¹" to """\frac{d}{dx}x^n=nx^{n-1}""",
    "(fg)′ = f′g + fg′" to """(fg)'=f'g+fg'""",
    "∫ xⁿ dx = xⁿ⁺¹ / (n + 1) + C" to """\int x^n\,dx=\frac{x^{n+1}}{n+1}+C,\quad n\ne-1""",
)

@Composable
internal fun MathNotes(close: () -> Unit) {
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp)) {
                TextButton(close) { Text(beta190Text("Назад", "Back", "Назад", "Zurück", "Wstecz")) }
                Text(mathNotesTitle(), style = MaterialTheme.typography.headlineSmall)
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)) {
                    items(formulas) { (formula, latex) ->
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(formula, style = MaterialTheme.typography.titleMedium)
                                Text(latex, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
