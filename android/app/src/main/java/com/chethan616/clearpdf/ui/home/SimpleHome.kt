package com.chethan616.clearpdf.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chethan616.clearpdf.R
import com.chethan616.clearpdf.ui.AppViewModel
import com.chethan616.clearpdf.ui.FilePickKind
import com.chethan616.clearpdf.ui.LucideIcons
import com.chethan616.clearpdf.ui.glass.GlassIcon
import com.chethan616.clearpdf.ui.theme.Candy
import com.chethan616.clearpdf.ui.theme.ClearType
import com.chethan616.clearpdf.ui.theme.clear
import com.chethan616.clearpdf.ui.viewer.formatSize
import androidx.compose.ui.res.stringResource

/**
 * The home screen: one list of the files he has opened or saved, newest first, and the plus as the
 * only way in. No sections, no cards, no chips, no hero — the desk it replaced is still in
 * [DeskHomeScreen] if it is ever wanted back.
 */
@Composable
fun HomeScreen(vm: AppViewModel, desk: DeskState, folderId: String? = null) {
    val c = clear
    var query by rememberSaveable { mutableStateOf("") }
    // newest first, and narrowed by the search box without any other chrome
    val rows = remember(vm.recentList) { vm.recentRows().sortedByDescending { it.date } }
    val shown = remember(rows, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) rows else rows.filter { it.name.lowercase().contains(q) }
    }
    Box(Modifier.fillMaxSize().background(c.canvas)) {
        Column(Modifier.fillMaxSize()) {
            Text(
                stringResource(R.string.app_name),
                style = ClearType.Headline,
                color = c.ink,
                modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 10.dp),
            )
            // search, quietly: one line, the theme's ink, no box around it
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .height(44.dp)
                    .background(c.glass, RoundedCornerShape(14.dp))
                    .border(1.dp, c.line, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIcon(LucideIcons.Search, null, Modifier.size(17.dp), tint = c.inkSoft)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(stringResource(R.string.home_search_your_files), style = ClearType.Label, color = c.inkSoft, maxLines = 1)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = c.ink, fontSize = 15.sp),
                        cursorBrush = SolidColor(Candy.Sky),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                Modifier.fillMaxSize(),
                // room for the plus, so it never sits on the last file
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 96.dp),
            ) {
                items(shown, key = { it.key }) { row -> FileListRow(row) }
                if (shown.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.empty_pdfs_body),
                            style = ClearType.Body,
                            color = c.inkSoft,
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 26.dp),
                        )
                    }
                }
            }
        }
        // the one way in: pick a file (the picker also takes a share intent)
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(22.dp)
                .size(56.dp)
                .background(Candy.Sky, CircleShape)
                .clickable { vm.pickFiles(FilePickKind.Open) },
            contentAlignment = Alignment.Center,
        ) {
            GlassIcon(LucideIcons.Plus, null, Modifier.size(24.dp), tint = Color.White)
        }
    }
}

/** One file: its type's glyph, its name, and type, size and date under it. */
@Composable
private fun FileListRow(row: FileRow) {
    val c = clear
    val kind = row.name.substringAfterLast('.', "").uppercase()
    val accent = when (kind) {
        "PDF" -> Candy.Tomato
        "DOC", "DOCX", "ODT", "RTF" -> Candy.Sky
        "PPT", "PPTX" -> Candy.Bubblegum
        "XLS", "XLSX", "CSV" -> Candy.Mint
        else -> c.inkSoft
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { row.open() }
            .padding(horizontal = 22.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).background(accent.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            GlassIcon(LucideIcons.FileText, null, Modifier.size(20.dp), tint = accent)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(row.name, style = ClearType.Title, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    kind.takeIf { it.isNotEmpty() },
                    formatSize(row.size),
                    whenLabel(row.date),
                ).joinToString("  ·  "),
                style = ClearType.Caption,
                color = c.inkSoft,
                maxLines = 1,
            )
        }
    }
}
