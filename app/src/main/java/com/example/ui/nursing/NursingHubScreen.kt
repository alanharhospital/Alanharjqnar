package com.example.ui.nursing

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalAppStrings
import com.example.data.local.NursingHandoverStore
import com.example.ui.components.NoExtractImeContainer
import com.example.ui.components.consumeAncestorWindowInsets

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NursingHubScreen(
    onBack: () -> Unit
) {
    val strings = LocalAppStrings.current
    val isArabic = strings.isArabic
    val copy = remember(isArabic) { nursingHubCopy(isArabic) }
    val context = LocalContext.current
    val handoverStore = remember(context) { NursingHandoverStore(context) }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    BackHandler { onBack() }

    NoExtractImeContainer {
    Scaffold(
        modifier = Modifier.consumeAncestorWindowInsets(),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("nursing_hub_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = copy.backDesc
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = copy.hubTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = copy.hubSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                edgePadding = 12.dp
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(copy.tabSbar) },
                    icon = { Icon(Icons.Filled.Assignment, contentDescription = null) },
                    modifier = Modifier.testTag("nursing_tab_sbar")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(copy.tabFluids) },
                    icon = { Icon(Icons.Filled.WaterDrop, contentDescription = null) },
                    modifier = Modifier.testTag("nursing_tab_fluids")
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text(copy.tabDosage) },
                    icon = { Icon(Icons.Filled.Medication, contentDescription = null) },
                    modifier = Modifier.testTag("nursing_tab_dosage")
                )
                Tab(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    text = { Text(copy.tabScales) },
                    icon = { Icon(Icons.Filled.FactCheck, contentDescription = null) },
                    modifier = Modifier.testTag("nursing_tab_scales")
                )
                Tab(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    text = { Text(copy.tabCarePlans) },
                    icon = { Icon(Icons.Filled.MenuBook, contentDescription = null) },
                    modifier = Modifier.testTag("nursing_tab_care_plans")
                )
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = copy.offlineBanner,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (selectedTab) {
                    0 -> SbarHandoverTab(copy = copy, isArabic = isArabic, store = handoverStore)
                    1 -> FluidBalanceAndIvTab(copy = copy)
                    2 -> ClinicalDosageAndRenalTab(copy = copy)
                    3 -> NursingScalesTab(copy = copy, isArabic = isArabic)
                    else -> NursingCarePlansTab(copy = copy, isArabic = isArabic)
                }
            }
        }
    }
    }
}
