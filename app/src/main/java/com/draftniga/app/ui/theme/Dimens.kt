package com.draftniga.app.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp


object Space {
    val s4 = 4.dp
    val s8 = 8.dp
    val s12 = 12.dp
    val s16 = 16.dp
    val s24 = 24.dp
    val s32 = 32.dp
    val screenH = 16.dp
    val overlay = 10.dp
}


object Radius {
    val r4 = 4.dp
    val r8 = 8.dp
    val r12 = 12.dp
}

object Corners {
    val r4: Shape = RoundedCornerShape(Radius.r4)
    val r8: Shape = RoundedCornerShape(Radius.r8)
    val r12: Shape = RoundedCornerShape(Radius.r12)
    val sheetTop: Shape = RoundedCornerShape(topStart = Radius.r12, topEnd = Radius.r12)
    val circle: Shape = CircleShape
}


object Sizes {
    val slot = 44.dp
    val line = 64.dp
    val leadLine = 96.dp
    val tableRow = 44.dp
    val settingsRow = 52.dp
    val tabBar = 52.dp
    val touch = 48.dp
    val button = 44.dp
    val buttonCompact = 36.dp
    val maxDraftWidth = 560.dp
    val maxContentWidth = 720.dp
    
    val topBar = 56.dp
    val wideBreakpoint = 760.dp
    val banRow = 36.dp
    val banLabel = 40.dp
    val banSlotMax = 30.dp
    val boardHeader = 28.dp
    val boardHead = 36.dp
    val tideBlock = 36.dp
    val nextHeader = 40.dp
    val barLabel = 64.dp
    val figureCol = 40.dp
    val miniHead = 24.dp
    val pickerHead = 64.dp
    val tideSheet = 6.dp
    
    val rule = 2.dp
    val rankCol = 20.dp
    val rowHead = 40.dp
    val leadHead = 64.dp
    val splashMark = 156.dp
    val splashLine = 208.dp
    val splashBar = 5.dp
    val indent = 56.dp
    val widePane = 360.dp
    val sheetDrag = 72.dp
    
    val modeRow = 44.dp
    val heroCard = 96.dp
    val edgeHead = 52.dp
    val rankHead = 32.dp
    val rankFigure = 52.dp
    val tierLabel = 40.dp
    val detailLabel = 96.dp
    
    val panelHeader = 40.dp
    val panelTabs = 36.dp
    val panelGlyph = 20.dp
    val panelMark = 20.dp
    val panelTide = 3.dp
    val headerAction = 40.dp
    val bubble = 44.dp
    val bubblePing = 6.dp
    val overlaySlotHead = 28.dp
    val overlayTap = 32.dp
    val overlayLeadLine = 72.dp
    val overlayLine = 56.dp
    val sheetHead = 50.dp
    val sheetEdgeHead = 36.dp
    
    val slotSearchRow = 52.dp
    val slotSearchTile = 72.dp
    
    val overlayCompactLine = 48.dp
    val overlaySwitch = 28.dp
}
