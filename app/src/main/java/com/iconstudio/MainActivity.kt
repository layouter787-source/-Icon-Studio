package com.iconstudio

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.os.Bundle
import android.util.Base64
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.File
import org.json.JSONObject
import kotlin.math.min
import com.caverock.androidsvg.SVG

enum class Tool { PEN, LINE, RECT, CIRCLE, ERASER, TEXT, BEZIER, NODE, MOVE }
data class Mark(val points: List<Offset>, val color: Color, val width: Float, val tool: Tool, val text: String? = null, val bitmap: Bitmap? = null, val endColor: Color? = null, val filled: Boolean = false)
data class Layer(val name: String, val marks: List<Mark>, val visible: Boolean = true)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { IconStudioApp() }
    }
}

@Composable
private fun IconStudioApp() {
    val context = LocalContext.current
    val layers = remember { mutableStateListOf(Layer("Camada 1", emptyList())) }
    LaunchedEffect(Unit) { loadProject(context)?.let { layers.clear(); layers.addAll(it) } }
    var activeLayer by remember { mutableIntStateOf(0) }
    var tool by remember { mutableStateOf(Tool.PEN) }
    var color by remember { mutableStateOf(Color(0xFF20242B)) }
    var brushSize by remember { mutableFloatStateOf(8f) }
    var activeMark by remember { mutableStateOf<Mark?>(null) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var showLayers by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    var showTextDialog by remember { mutableStateOf(false) }
    var textDraft by remember { mutableStateOf("Texto") }
    var textSize by remember { mutableFloatStateOf(32f) }
    var gradientEnabled by remember { mutableStateOf(false) }
    var secondaryColor by remember { mutableStateOf(Color(0xFF2563EB)) }
    var fillShapes by remember { mutableStateOf(false) }
    var selectedNodeMark by remember { mutableIntStateOf(-1) }
    var selectedNode by remember { mutableIntStateOf(-1) }
    var selectedMoveMark by remember { mutableIntStateOf(-1) }
    var moveLastPoint by remember { mutableStateOf(Offset.Zero) }
    var showRenameLayer by remember { mutableStateOf(false) }
    var showFileMenu by remember { mutableStateOf(false) }
    var showNewProjectConfirm by remember { mutableStateOf(false) }
    var showColorPicker by remember { mutableStateOf(false) }
    var colorPickerForSecondary by remember { mutableStateOf(false) }
    var pickerRed by remember { mutableFloatStateOf(32f) }
    var pickerGreen by remember { mutableFloatStateOf(36f) }
    var pickerBlue by remember { mutableFloatStateOf(43f) }
    var openLayerMenu by remember { mutableIntStateOf(-1) }
    var renameLayerIndex by remember { mutableIntStateOf(-1) }
    var renameLayerDraft by remember { mutableStateOf("") }
    var transparentExport by remember { mutableStateOf(false) }
    var selectedFilter by remember { mutableStateOf(IconFilter.ORIGINAL) }
    var showGrid by remember { mutableStateOf(false) }
    val undo = remember { mutableStateListOf<List<Layer>>() }
    val redo = remember { mutableStateListOf<List<Layer>>() }
    val palette = listOf(Color(0xFF20242B), Color(0xFFFFFFFF), Color(0xFF2563EB), Color(0xFFEF4444), Color(0xFFF59E0B), Color(0xFF10B981), Color(0xFF8B5CF6), Color(0xFFEC4899))

    fun snapshot() { undo.add(layers.toList()); if (undo.size > 40) undo.removeAt(0); redo.clear() }
    fun finishMark() {
        val m = activeMark ?: return
        snapshot()
        val old = layers[activeLayer]
        layers[activeLayer] = old.copy(marks = old.marks + m)
        activeMark = null
    }
    fun saveProject() {
        val root = JSONObject()
        val layerArray = JSONArray()
        layers.forEach { layer ->
            val lj = JSONObject().put("name", layer.name).put("visible", layer.visible)
            val marks = JSONArray()
            layer.marks.forEach { mark ->
                val mj = JSONObject().put("color", mark.color.toArgb()).put("width", mark.width).put("tool", mark.tool.name)
                mark.text?.let { mj.put("text", it) }
                mark.endColor?.let { mj.put("endColor", it.toArgb()) }
                mj.put("filled", mark.filled)
                mark.bitmap?.let { bitmap ->
                    val bytes = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes)
                    mj.put("bitmap", Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP))
                }
                val pts = JSONArray()
                mark.points.forEach { pts.put(JSONArray().put(it.x).put(it.y)) }
                mj.put("points", pts); marks.put(mj)
            }
            lj.put("marks", marks); layerArray.put(lj)
        }
        root.put("formatVersion", 1)
        root.put("layers", layerArray)
        runCatching { File(context.filesDir, "current.iconstudio").writeText(root.toString()) }
            .onSuccess { Toast.makeText(context, "Projeto guardado neste dispositivo", Toast.LENGTH_SHORT).show() }
            .onFailure { Toast.makeText(context, "Não foi possível guardar: ${it.message}", Toast.LENGTH_LONG).show() }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val mime = context.contentResolver.getType(uri)
                val importedBitmap = context.contentResolver.openInputStream(uri)?.use { input ->
                    if (mime == "image/svg+xml" || uri.toString().endsWith(".svg", true)) {
                        val svg = SVG.getFromInputStream(input)
                        val picture = svg.renderToPicture(1024, 1024)
                        Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888).also { bmp ->
                            android.graphics.Canvas(bmp).drawPicture(picture)
                        }
                    } else BitmapFactory.decodeStream(input)
                } ?: error("Formato de imagem não suportado")
                val longest = maxOf(importedBitmap.width, importedBitmap.height)
                val bitmap = if (longest > 2048) {
                    val factor = 2048f / longest
                    Bitmap.createScaledBitmap(importedBitmap,
                        (importedBitmap.width * factor).toInt().coerceAtLeast(1),
                        (importedBitmap.height * factor).toInt().coerceAtLeast(1), true
                    ).also { if (it !== importedBitmap) importedBitmap.recycle() }
                } else importedBitmap
                snapshot()
                val target = layers[activeLayer]
                val aspect = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)
                val drawWidth = if (aspect >= 1f) 320f else 320f * aspect
                val drawHeight = if (aspect >= 1f) 320f / aspect else 320f
                val start = Offset(256f - drawWidth / 2f, 256f - drawHeight / 2f)
                val end = Offset(256f + drawWidth / 2f, 256f + drawHeight / 2f)
                layers[activeLayer] = target.copy(marks = target.marks + Mark(
                    listOf(start, end), Color.White, 1f, Tool.PEN, bitmap = bitmap
                ))
                Toast.makeText(context, "Imagem importada para a camada atual", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Não foi possível importar: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val projectFileSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching {
            val projectFile = File(context.filesDir, "current.iconstudio")
            val raw = projectFile.takeIf { it.exists() }?.readText() ?: error("Guarda o projeto primeiro")
            context.contentResolver.openOutputStream(uri)?.use { it.write(raw.toByteArray(Charsets.UTF_8)) }
                ?: error("Não foi possível escrever o projeto")
            Toast.makeText(context, "Projeto exportado", Toast.LENGTH_SHORT).show()
        }.onFailure { Toast.makeText(context, "Falha ao guardar: ${it.message}", Toast.LENGTH_LONG).show() }
    }
    val projectFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("Ficheiro vazio")
            JSONObject(raw).getJSONArray("layers")
            File(context.filesDir, "current.iconstudio").writeText(raw)
            val loaded = loadProject(context) ?: error("Projeto inválido")
            layers.clear(); layers.addAll(loaded); activeLayer = 0
            undo.clear(); redo.clear()
            Toast.makeText(context, "Projeto aberto com sucesso", Toast.LENGTH_SHORT).show()
        }.onFailure { Toast.makeText(context, "Falha ao abrir projeto: ${it.message}", Toast.LENGTH_LONG).show() }
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF2563EB), background = Color(0xFFF3F5F8), surface = Color.White)) {
        Column(Modifier.fillMaxSize().background(Color(0xFFF3F5F8))) {
            Row(Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ICON STUDIO", fontSize = 17.sp, fontWeight = FontWeight.Black, color = Color(0xFF182230), letterSpacing = 1.4.sp)
                    Text("Editor vetorial", fontSize = 11.sp, color = Color(0xFF7A8493))
                }
                IconButton(onClick = { if (undo.isNotEmpty()) { redo.add(layers.toList()); val s = undo.removeAt(undo.lastIndex); layers.clear(); layers.addAll(s); activeLayer = activeLayer.coerceIn(0, layers.lastIndex) } }) { Icon(Icons.Default.Undo, "Desfazer") }
                IconButton(onClick = { if (redo.isNotEmpty()) { undo.add(layers.toList()); val s = redo.removeAt(redo.lastIndex); layers.clear(); layers.addAll(s); activeLayer = activeLayer.coerceIn(0, layers.lastIndex) } }) { Icon(Icons.Default.Redo, "Refazer") }
                Box {
                    IconButton(onClick = { showFileMenu = true }) { Icon(Icons.Default.FolderOpen, "Ficheiro") }
                    DropdownMenu(expanded = showFileMenu, onDismissRequest = { showFileMenu = false }) {
                        DropdownMenuItem(text = { Text("Novo projeto") }, onClick = { showFileMenu = false; showNewProjectConfirm = true })
                        DropdownMenuItem(text = { Text("Abrir projeto") }, onClick = { showFileMenu = false; projectFilePicker.launch(arrayOf("application/json", "application/octet-stream")) })
                        DropdownMenuItem(text = { Text("Guardar projeto") }, onClick = { showFileMenu = false; saveProject() })
                        DropdownMenuItem(text = { Text("Guardar como .iconstudio") }, onClick = { showFileMenu = false; saveProject(); projectFileSaver.launch("IconStudio.iconstudio") })
                        DropdownMenuItem(text = { Text("Importar imagem / SVG") }, onClick = { showFileMenu = false; imagePicker.launch(arrayOf("image/*", "image/svg+xml")) })
                    }
                }
                IconButton(onClick = { showExport = true }) { Icon(Icons.Default.FileDownload, "Exportar") }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Tool.entries.forEach { t ->
                    val selected = tool == t
                    FilledTonalButton(onClick = { tool = t; if (t == Tool.TEXT) showTextDialog = true }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp), colors = ButtonDefaults.filledTonalButtonColors(containerColor = if (selected) Color(0xFFDBEAFE) else Color.White, contentColor = if (selected) Color(0xFF1D4ED8) else Color(0xFF475467))) {
                        Icon(when(t) { Tool.PEN -> Icons.Default.Edit; Tool.LINE -> Icons.Default.ShowChart; Tool.RECT -> Icons.Default.Rectangle; Tool.CIRCLE -> Icons.Default.Circle; Tool.ERASER -> Icons.Default.AutoFixNormal; Tool.TEXT -> Icons.Default.TextFields; Tool.BEZIER -> Icons.Default.Gesture; Tool.NODE -> Icons.Default.ControlPoint; Tool.MOVE -> Icons.Default.OpenWith }, null, Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp)); Text(when(t) { Tool.PEN -> "Traço"; Tool.LINE -> "Linha"; Tool.RECT -> "Retângulo"; Tool.CIRCLE -> "Círculo"; Tool.ERASER -> "Borracha"; Tool.TEXT -> "Texto"; Tool.BEZIER -> "Curva"; Tool.NODE -> "Nós"; Tool.MOVE -> "Mover" }, fontSize = 11.sp)
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp).background(Color(0xFFE6EAF0), RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxHeight().aspectRatio(1f).background(Color.White, RoundedCornerShape(5.dp)).pointerInput(tool, color, brushSize, activeLayer, zoom, gradientEnabled, secondaryColor, fillShapes) {
                    detectDragGestures(onDragStart = { p ->
                        var q = Offset(p.x * 512f / size.width, p.y * 512f / size.height)
                        q = Offset((q.x - 256f) / zoom + 256f, (q.y - 256f) / zoom + 256f)
                        if (tool == Tool.NODE) {
                            val marks = layers[activeLayer].marks
                            val candidate = marks.withIndex()
                                .filter { it.value.tool == Tool.BEZIER || it.value.tool == Tool.PEN || it.value.tool == Tool.LINE }
                                .flatMap { entry ->
                                    entry.value.points.mapIndexed { pointIndex, point ->
                                        Triple(entry.index, pointIndex, point.minus(q).getDistance())
                                    }
                                }.minByOrNull { it.third }
                            if (candidate != null && candidate.third < 36f) {
                                snapshot()
                                selectedNodeMark = candidate.first
                                selectedNode = candidate.second
                            } else {
                                selectedNodeMark = -1
                                selectedNode = -1
                            }
                        } else if (tool == Tool.MOVE) {
                            val marks = layers[activeLayer].marks
                            val index = marks.indices.reversed().firstOrNull { markIndex ->
                                val mark = marks[markIndex]
                                val pts = mark.points
                                if (pts.isEmpty()) false else {
                                    val left = pts.minOf { it.x } - 24f
                                    val right = pts.maxOf { it.x } + if (mark.text != null) mark.width * (mark.text.length + 1) else 24f
                                    val top = pts.minOf { it.y } - 32f
                                    val bottom = pts.maxOf { it.y } + 32f
                                    q.x in left..right && q.y in top..bottom
                                }
                            }
                            selectedMoveMark = index ?: -1
                            moveLastPoint = q
                            if (selectedMoveMark >= 0) snapshot()
                        } else if (tool != Tool.TEXT) {
                            activeMark = Mark(listOf(q), if (tool == Tool.ERASER) Color.Transparent else color,
                                if (tool == Tool.ERASER) brushSize*2.5f else brushSize, tool,
                                endColor = if (gradientEnabled) secondaryColor else null, filled = fillShapes)
                        }
                    }, onDrag = { change, _ ->
                        var q = Offset(change.position.x * 512f / size.width, change.position.y * 512f / size.height)
                        q = Offset((q.x - 256f) / zoom + 256f, (q.y - 256f) / zoom + 256f)
                        if (tool == Tool.NODE && selectedNodeMark >= 0 && selectedNode >= 0) {
                            val oldLayer = layers[activeLayer]
                            val oldMark = oldLayer.marks[selectedNodeMark]
                            val pts = oldMark.points.toMutableList()
                            pts[selectedNode] = q
                            val newMarks = oldLayer.marks.toMutableList()
                            newMarks[selectedNodeMark] = oldMark.copy(points = pts)
                            layers[activeLayer] = oldLayer.copy(marks = newMarks)
                        } else if (tool == Tool.MOVE && selectedMoveMark >= 0) {
                            val delta = q - moveLastPoint
                            val oldLayer = layers[activeLayer]
                            val oldMark = oldLayer.marks[selectedMoveMark]
                            val moved = oldMark.copy(points = oldMark.points.map { it + delta })
                            val newMarks = oldLayer.marks.toMutableList()
                            newMarks[selectedMoveMark] = moved
                            layers[activeLayer] = oldLayer.copy(marks = newMarks)
                            moveLastPoint = q
                        } else {
                            activeMark = activeMark?.let { it.copy(points = it.points + q) }
                        }
                    }, onDragEnd = {
                        if (tool == Tool.NODE) { selectedNodeMark = -1; selectedNode = -1 }
                        else if (tool == Tool.MOVE) { /* keep selection for duplicate/delete */ }
                        else finishMark()
                    })
                }) {
                    val sx = size.width / 512f
                    val sy = size.height / 512f
                    val center = Offset(256f, 256f)
                    withTransform({ scale(sx, sy, Offset.Zero); translate(center.x, center.y); scale(zoom, zoom, Offset.Zero); translate(-center.x, -center.y) }) {
                        drawRect(Color.White, size = Size(512f, 512f))
                        if (showGrid) {
                            for (v in 0..512 step 32) {
                                drawLine(Color(0xFFE9EDF2), Offset(v.toFloat(), 0f), Offset(v.toFloat(), 512f), 1f)
                                drawLine(Color(0xFFE9EDF2), Offset(0f, v.toFloat()), Offset(512f, v.toFloat()), 1f)
                            }
                        }
                        layers.forEachIndexed { layerIndex, layer ->
                            if (layer.visible) {
                                val layerSave = drawContext.canvas.nativeCanvas.saveLayer(0f, 0f, 512f, 512f, null)
                                layer.marks.forEach { drawMark(it) }
                                if (layerIndex == activeLayer) activeMark?.let { drawMark(it) }
                                drawContext.canvas.nativeCanvas.restoreToCount(layerSave)
                            }
                        }
                        if (tool == Tool.MOVE && selectedMoveMark in layers[activeLayer].marks.indices) {
                            val selected = layers[activeLayer].marks[selectedMoveMark]
                            if (selected.points.isNotEmpty()) {
                                val left = selected.points.minOf { it.x } - 6f
                                val top = selected.points.minOf { it.y } - 6f
                                val right = selected.points.maxOf { it.x } + 6f
                                val bottom = selected.points.maxOf { it.y } + 6f
                                drawRect(Color(0xFF2563EB), Offset(left, top), Size(right-left, bottom-top), style = DrawStroke(width = 2f))
                            }
                        }
                        if (tool == Tool.NODE) {
                            val layerMarks = layers[activeLayer].marks
                            val index = if (selectedNodeMark >= 0) selectedNodeMark else layerMarks.indexOfLast { it.tool == Tool.BEZIER || it.tool == Tool.PEN || it.tool == Tool.LINE }
                            layerMarks.getOrNull(index)?.points?.forEach { point ->
                                drawCircle(Color(0xFF2563EB), 6f, point)
                                drawCircle(Color.White, 2.5f, point)
                            }
                        }
                    }
                }
                Column(Modifier.align(Alignment.BottomEnd).padding(10.dp), horizontalAlignment = Alignment.End) {
                    FilledTonalIconButton(onClick = { showGrid = !showGrid }) { Icon(Icons.Default.GridOn, if (showGrid) "Ocultar grelha" else "Mostrar grelha") }
                    FilledTonalIconButton(onClick = { zoom = (zoom * 1.2f).coerceAtMost(4f) }) { Icon(Icons.Default.Add, "Aumentar zoom") }
                    Spacer(Modifier.height(5.dp))
                    FilledTonalIconButton(onClick = { zoom = (zoom / 1.2f).coerceAtLeast(.25f) }) { Icon(Icons.Default.Remove, "Diminuir zoom") }
                    Text("${(zoom*100).toInt()}%", fontSize = 10.sp, color = Color.DarkGray)
                }
            }
            Column(Modifier.fillMaxWidth().background(Color.White).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("COR", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF667085))
                    Spacer(Modifier.width(10.dp))
                    palette.forEach { c -> Box(Modifier.padding(end = 8.dp).size(25.dp).background(c, CircleShape).border(if (color == c) 2.dp else 1.dp, if (color == c) Color(0xFF2563EB) else Color(0xFFD0D5DD), CircleShape).clickable { color = c }) }
                    IconButton(onClick = {
                        colorPickerForSecondary = false
                        pickerRed = color.red * 255f; pickerGreen = color.green * 255f; pickerBlue = color.blue * 255f
                        showColorPicker = true
                    }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Palette, "Escolher cor personalizada") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { showLayers = true }) { Icon(Icons.Default.Layers, null, Modifier.size(18.dp)); Text("Camadas") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Espessura", fontSize = 11.sp, color = Color(0xFF667085))
                    Slider(value = brushSize, onValueChange = { brushSize = it }, valueRange = 1f..36f, modifier = Modifier.weight(1f))
                    Text("${brushSize.toInt()} px", fontSize = 11.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = gradientEnabled, onCheckedChange = { gradientEnabled = it })
                        Text("Gradiente", fontSize = 11.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = fillShapes, onCheckedChange = { fillShapes = it })
                        Text("Preencher formas", fontSize = 11.sp)
                    }
                }
                if (selectedMoveMark in layers[activeLayer].marks.indices) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        snapshot()
                        val layer = layers[activeLayer]
                        val source = layer.marks[selectedMoveMark]
                        val copy = source.copy(points = source.points.map { Offset(it.x + 16f, it.y + 16f) })
                        layers[activeLayer] = layer.copy(marks = layer.marks + copy)
                        selectedMoveMark = layers[activeLayer].marks.lastIndex
                    }) { Icon(Icons.Default.ContentCopy, null); Text("Duplicar") }
                    TextButton(onClick = {
                        snapshot()
                        val layer = layers[activeLayer]
                        layers[activeLayer] = layer.copy(marks = layer.marks.filterIndexed { index, _ -> index != selectedMoveMark })
                        selectedMoveMark = -1
                    }) { Icon(Icons.Default.DeleteOutline, null); Text("Eliminar seleção") }
                }
                if (gradientEnabled) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Cor final", fontSize = 11.sp, color = Color(0xFF667085))
                    Spacer(Modifier.width(8.dp))
                    palette.forEach { c ->
                        Box(Modifier.padding(end = 6.dp).size(22.dp)
                            .background(c, CircleShape)
                            .border(if (secondaryColor == c) 2.dp else 1.dp, if (secondaryColor == c) Color(0xFF2563EB) else Color(0xFFD0D5DD), CircleShape)
                            .clickable { secondaryColor = c })
                    }
                    IconButton(onClick = {
                        colorPickerForSecondary = true
                        pickerRed = secondaryColor.red * 255f; pickerGreen = secondaryColor.green * 255f; pickerBlue = secondaryColor.blue * 255f
                        showColorPicker = true
                    }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Palette, "Escolher segunda cor personalizada") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    palette.forEach { c -> Box(Modifier.size(1.dp)) }
                }
            }
        }
        // Palette controls are separate so each swatch remains an actual action.
        if (showNewProjectConfirm) AlertDialog(
            onDismissRequest = { showNewProjectConfirm = false },
            title = { Text("Criar novo projeto?") },
            text = { Text("O desenho atual será substituído. Guarda o projeto antes de continuar se quiseres mantê-lo.") },
            confirmButton = {
                TextButton(onClick = {
                    layers.clear()
                    layers.add(Layer("Camada 1", emptyList()))
                    activeLayer = 0
                    activeMark = null
                    selectedMoveMark = -1
                    selectedNodeMark = -1
                    selectedNode = -1
                    undo.clear(); redo.clear()
                    context.getSharedPreferences("icon_studio", 0).edit().remove("project").apply()
                    File(context.filesDir, "current.iconstudio").writeText(
                        JSONObject().put("formatVersion", 1).put("layers",
                            JSONArray().put(JSONObject().put("name", "Camada 1").put("visible", true).put("marks", JSONArray()))
                        ).toString()
                    )
                    showNewProjectConfirm = false
                }) { Text("Criar") }
            },
            dismissButton = { TextButton(onClick = { showNewProjectConfirm = false }) { Text("Cancelar") } }
        )
        if (showColorPicker) AlertDialog(
            onDismissRequest = { showColorPicker = false },
            title = { Text(if (colorPickerForSecondary) "Segunda cor personalizada" else "Cor personalizada") },
            text = {
                Column {
                    Box(Modifier.fillMaxWidth().height(28.dp).background(
                        Color(pickerRed / 255f, pickerGreen / 255f, pickerBlue / 255f), RoundedCornerShape(8.dp)
                    ))
                    Text("Vermelho: ${pickerRed.toInt()}", fontSize = 12.sp)
                    Slider(value = pickerRed, onValueChange = { pickerRed = it }, valueRange = 0f..255f)
                    Text("Verde: ${pickerGreen.toInt()}", fontSize = 12.sp)
                    Slider(value = pickerGreen, onValueChange = { pickerGreen = it }, valueRange = 0f..255f)
                    Text("Azul: ${pickerBlue.toInt()}", fontSize = 12.sp)
                    Slider(value = pickerBlue, onValueChange = { pickerBlue = it }, valueRange = 0f..255f)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val chosen = Color(pickerRed / 255f, pickerGreen / 255f, pickerBlue / 255f)
                    if (colorPickerForSecondary) secondaryColor = chosen else color = chosen
                    showColorPicker = false
                }) { Text("Aplicar cor") }
            },
            dismissButton = { TextButton(onClick = { showColorPicker = false }) { Text("Cancelar") } }
        )
        if (showTextDialog) AlertDialog(
            onDismissRequest = { showTextDialog = false },
            title = { Text("Adicionar texto vetorial") },
            text = {
                Column {
                    OutlinedTextField(value = textDraft, onValueChange = { textDraft = it }, label = { Text("Texto") }, singleLine = false)
                    Spacer(Modifier.height(8.dp))
                    Text("Tamanho: ${textSize.toInt()} px")
                    Slider(value = textSize, onValueChange = { textSize = it }, valueRange = 12f..120f)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (textDraft.isNotBlank()) {
                        snapshot()
                        val layer = layers[activeLayer]
                        layers[activeLayer] = layer.copy(marks = layer.marks + Mark(
                            listOf(Offset(64f, 256f)), color, textSize, Tool.TEXT, text = textDraft,
                            endColor = if (gradientEnabled) secondaryColor else null
                        ))
                    }
                    showTextDialog = false
                }) { Text("Adicionar") }
            },
            dismissButton = { TextButton(onClick = { showTextDialog = false }) { Text("Cancelar") } }
        )
        if (showRenameLayer) AlertDialog(
            onDismissRequest = { showRenameLayer = false },
            title = { Text("Renomear camada") },
            text = { OutlinedTextField(value = renameLayerDraft, onValueChange = { renameLayerDraft = it }, singleLine = true, label = { Text("Nome da camada") }) },
            confirmButton = {
                TextButton(onClick = {
                    val index = renameLayerIndex
                    if (index in layers.indices && renameLayerDraft.isNotBlank()) {
                        snapshot()
                        layers[index] = layers[index].copy(name = renameLayerDraft.trim())
                    }
                    showRenameLayer = false
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { showRenameLayer = false }) { Text("Cancelar") } }
        )
        if (showLayers) AlertDialog(onDismissRequest = { showLayers = false }, title = { Text("Camadas") }, text = {
            Column {
                layers.forEachIndexed { i, layer ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = activeLayer == i, onClick = { activeLayer = i; selectedMoveMark = -1 })
                        Text(layer.name, Modifier.weight(1f))
                        IconButton(onClick = { snapshot(); layers[i] = layer.copy(visible = !layer.visible) }) { Icon(if (layer.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff, "Visibilidade") }
                        Box {
                            IconButton(onClick = { openLayerMenu = i }) { Icon(Icons.Default.MoreVert, "Mais opções da camada") }
                            DropdownMenu(expanded = openLayerMenu == i, onDismissRequest = { openLayerMenu = -1 }) {
                                DropdownMenuItem(text = { Text("Renomear") }, onClick = { openLayerMenu = -1; renameLayerIndex = i; renameLayerDraft = layer.name; showRenameLayer = true })
                                DropdownMenuItem(text = { Text("Mover para cima") }, enabled = i > 0, onClick = {
                                    openLayerMenu = -1
                                    if (i > 0) { snapshot(); val item = layers.removeAt(i); layers.add(i-1,item); if (activeLayer == i) activeLayer=i-1 else if (activeLayer == i-1) activeLayer=i }
                                })
                                DropdownMenuItem(text = { Text("Mover para baixo") }, enabled = i < layers.lastIndex, onClick = {
                                    openLayerMenu = -1
                                    if (i < layers.lastIndex) { snapshot(); val item = layers.removeAt(i); layers.add(i+1,item); if (activeLayer == i) activeLayer=i+1 else if (activeLayer == i+1) activeLayer=i }
                                })
                                DropdownMenuItem(text = { Text("Eliminar") }, enabled = layers.size > 1, onClick = {
                                    openLayerMenu = -1
                                    if (layers.size > 1) { snapshot(); layers.removeAt(i); activeLayer = activeLayer.coerceAtMost(layers.lastIndex) }
                                })
                            }
                        }
                    }
                }
                TextButton(onClick = { snapshot(); layers.add(Layer("Camada ${layers.size + 1}", emptyList())); activeLayer = layers.lastIndex }) { Icon(Icons.Default.Add, null); Text("Nova camada") }
            }
        }, confirmButton = { TextButton(onClick = { showLayers = false }) { Text("Fechar") } })
        if (showExport) AlertDialog(
            onDismissRequest = { showExport = false },
            title = { Text("Exportar ícone") },
            text = {
                Column {
                    Text("Escolhe o formato, o fundo e o filtro. Os ficheiros são guardados no armazenamento do dispositivo.")
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = transparentExport, onCheckedChange = { transparentExport = it })
                        Text("Fundo transparente (PNG e ICO)")
                    }
                    Text("Filtro aplicado na exportação", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(IconFilter.ORIGINAL, IconFilter.GRAYSCALE, IconFilter.SEPIA, IconFilter.INVERT).forEach { mode ->
                            FilterChip(selected = selectedFilter == mode, onClick = { selectedFilter = mode },
                                label = { Text(when(mode) { IconFilter.ORIGINAL -> "Normal"; IconFilter.GRAYSCALE -> "Cinza"; IconFilter.SEPIA -> "Sépia"; IconFilter.INVERT -> "Inverter" }, fontSize = 10.sp) })
                        }
                    }
                }
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    Row {
                        TextButton(onClick = { AdvancedExport.exportPng(context, layers.toList(), transparentExport, selectedFilter); showExport = false }) { Text("PNG") }
                        TextButton(onClick = { AdvancedExport.exportSvg(context, layers.toList(), selectedFilter); showExport = false }) { Text("SVG") }
                    }
                    Row {
                        TextButton(onClick = { AdvancedExport.exportPdf(context, layers.toList(), selectedFilter); showExport = false }) { Text("PDF") }
                        TextButton(onClick = { AdvancedExport.exportIco(context, layers.toList(), transparentExport, selectedFilter); showExport = false }) { Text("ICO") }
                    }
                    TextButton(onClick = { AdvancedExport.exportAndroidPack(context, layers.toList(), selectedFilter); showExport = false }) { Text("Pacote Android (ZIP)") }
                }
            },
            dismissButton = { TextButton(onClick = { showExport = false }) { Text("Cancelar") } }
        )
    }
}


private fun loadProject(context: android.content.Context): List<Layer>? {
    return try {
        val projectFile = File(context.filesDir, "current.iconstudio")
        val legacyRaw = context.getSharedPreferences("icon_studio", 0).getString("project", null)
        val raw = if (projectFile.exists()) projectFile.readText() else legacyRaw ?: return null
        if (!projectFile.exists() && legacyRaw != null) projectFile.writeText(legacyRaw)
        val arr = JSONObject(raw).getJSONArray("layers")
        buildList {
            for (i in 0 until arr.length()) {
                val lj = arr.getJSONObject(i)
                val marksJson = lj.getJSONArray("marks")
                val marks = buildList {
                    for (j in 0 until marksJson.length()) {
                        val mj = marksJson.getJSONObject(j)
                        val pointsJson = mj.getJSONArray("points")
                        val points = buildList {
                            for (k in 0 until pointsJson.length()) {
                                val point = pointsJson.getJSONArray(k)
                                add(Offset(point.getDouble(0).toFloat(), point.getDouble(1).toFloat()))
                            }
                        }
                        val bitmap = mj.optString("bitmap").takeIf { it.isNotBlank() }?.let {
                            val imageBytes = Base64.decode(it, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                        }
                        add(Mark(points, Color(mj.getInt("color")), mj.getDouble("width").toFloat(),
                            Tool.valueOf(mj.getString("tool")), mj.optString("text").takeIf { it.isNotBlank() }, bitmap,
                            mj.optInt("endColor", 0).takeIf { mj.has("endColor") }?.let { Color(it) },
                            mj.optBoolean("filled", false)))
                    }
                }
                add(Layer(lj.getString("name"), marks, lj.optBoolean("visible", true)))
            }
        }.ifEmpty { listOf(Layer("Camada 1", emptyList())) }
    } catch (_: Exception) { null }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMark(mark: Mark) {
    if (mark.points.isEmpty()) return
    mark.bitmap?.let { bitmap ->
        val a = mark.points.first()
        val b = mark.points.getOrNull(1) ?: Offset(a.x + 128f, a.y + 128f)
        val left = min(a.x, b.x).toInt()
        val top = min(a.y, b.y).toInt()
        val width = kotlin.math.abs(b.x - a.x).toInt().coerceAtLeast(1)
        val height = kotlin.math.abs(b.y - a.y).toInt().coerceAtLeast(1)
        drawImage(bitmap.asImageBitmap(), dstOffset = androidx.compose.ui.unit.IntOffset(left, top),
            dstSize = androidx.compose.ui.unit.IntSize(width, height))
        return
    }
    mark.text?.let { value ->
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mark.color.toArgb()
            textSize = mark.width
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.NORMAL)
            if (mark.endColor != null) shader = android.graphics.LinearGradient(
                mark.points.first().x, mark.points.first().y, mark.points.first().x + 80f, mark.points.first().y,
                mark.color.toArgb(), mark.endColor.toArgb(), android.graphics.Shader.TileMode.CLAMP
            )
        }
        drawContext.canvas.nativeCanvas.drawText(value, mark.points.first().x, mark.points.first().y, paint)
        return
    }
    val color = mark.color
    val start = mark.points.first()
    val end = mark.points.lastOrNull() ?: start
    val brush = mark.endColor?.let {
        Brush.linearGradient(listOf(color, it), start = start, end = if (end == start) Offset(start.x + 1f, start.y) else end)
    } ?: SolidColor(color)
    val stroke = DrawStroke(width = mark.width, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
    when (mark.tool) {
        Tool.PEN, Tool.BEZIER, Tool.ERASER -> {
            val p = Path().apply {
                moveTo(start.x, start.y)
                if (mark.tool == Tool.BEZIER && mark.points.size > 2) {
                    for (i in 1 until mark.points.size) {
                        val previous = mark.points[i - 1]
                        val current = mark.points[i]
                        val middle = Offset((previous.x + current.x) / 2f, (previous.y + current.y) / 2f)
                        quadraticTo(previous.x, previous.y, middle.x, middle.y)
                    }
                    lineTo(end.x, end.y)
                } else mark.points.drop(1).forEach { lineTo(it.x, it.y) }
            }
            val blend = if (mark.tool == Tool.ERASER) BlendMode.Clear else BlendMode.SrcOver
            drawPath(p, brush, style = stroke, blendMode = blend)
            if (mark.points.size == 1) drawCircle(color, mark.width/2f, start, blendMode = blend)
        }
        Tool.LINE -> if (mark.points.size > 1) drawLine(brush, start, end, mark.width, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        Tool.RECT -> if (mark.points.size > 1) {
            val left = min(start.x,end.x); val top = min(start.y,end.y)
            val rectSize = Size(kotlin.math.abs(end.x-start.x), kotlin.math.abs(end.y-start.y))
            if (mark.filled) drawRect(brush, Offset(left,top), rectSize)
            drawRect(brush, Offset(left,top), rectSize, style = stroke)
        }
        Tool.CIRCLE -> if (mark.points.size > 1) {
            val radius = (start-end).getDistance()
            if (mark.filled) drawCircle(brush, radius, start)
            drawCircle(brush, radius, start, style = stroke)
        }
        Tool.TEXT, Tool.NODE, Tool.MOVE -> Unit
    }
}

