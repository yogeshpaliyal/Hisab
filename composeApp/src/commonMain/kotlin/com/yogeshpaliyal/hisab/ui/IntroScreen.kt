package com.yogeshpaliyal.hisab.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private class IntroPage(val picture: ImageVector, val title: String, val body: String)

/** The pages; the README shows the same pictures and words (docs/intro). */
private val pages = listOf(
    IntroPage(
        Illustrations.Book,
        "One account book for your group",
        "Flatmates, a trip, a hostel room or a couple: add what you spend together, and Hisab works out who owes whom.",
    ),
    IntroPage(
        Illustrations.Nearby,
        "Phones update each other",
        "On the same Wi-Fi or near each other, phones swap new expenses by themselves. No internet, no sign-up.",
    ),
    IntroPage(
        Illustrations.Relay,
        "Changes pass along",
        "Missed someone today? Their expenses reach you through whoever they met. Or send an update on WhatsApp.",
    ),
    IntroPage(
        Illustrations.Settle,
        "Settle up simply",
        "See the fewest payments that clear everything. Free, no limits, and your records stay on your phones.",
    ),
)

/** First launch (and Settings › How Hisab works): four swipeable pages, then [onDone]. */
@Composable
fun IntroScreen(doneLabel: String, onDone: () -> Unit) {
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages.lastIndex
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).safeDrawingPadding().padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDone) { Text(if (last) "" else "Skip") }
        }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { i ->
            val page = pages[i]
            Column(
                Modifier.fillMaxSize().padding(horizontal = 28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    page.picture,
                    contentDescription = null,
                    modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(28.dp)),
                )
                Spacer(Modifier.height(32.dp))
                Text(page.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(
                    page.body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 420.dp),
                )
            }
        }
        // Page dots: the current one is a wider pill.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 20.dp)) {
            pages.indices.forEach { i ->
                val selected = i == pager.currentPage
                val width by animateDpAsState(if (selected) 24.dp else 8.dp, Motion.snappy())
                val color by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                )
                Box(Modifier.size(width = width, height = 8.dp).clip(CircleShape).background(color))
            }
        }
        Button(
            onClick = { if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
            modifier = Modifier.padding(horizontal = 28.dp).fillMaxWidth().height(56.dp),
            shape = MaterialTheme.shapes.large,
        ) { Text(if (last) doneLabel else "Next") }
    }
}
