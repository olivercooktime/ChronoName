package com.chrononame.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chrononame.app.domain.model.BrowseMode
import com.chrononame.app.domain.model.NamingConfig
import com.chrononame.app.domain.model.NamingDefaults
import com.chrononame.app.domain.model.SaveMode
import com.chrononame.app.domain.model.UserPreferences
import com.chrononame.app.domain.naming.FilenameGenerator
import com.chrononame.app.ui.theme.FilenameTextStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    onUpdateNamingConfig: (NamingConfig) -> Unit,
    onUpdateBrowseMode: (BrowseMode) -> Unit,
    onUpdateSaveMode: (SaveMode) -> Unit,
    onUpdateGridColumns: (Int) -> Unit,
    onBack: () -> Unit,
) {
    // Local editable draft state synced with valid persisted config
    var datePattern by remember(preferences.naming.datePattern) {
        mutableStateOf(preferences.naming.datePattern)
    }
    var prefix by remember(preferences.naming.prefix) {
        mutableStateOf(preferences.naming.prefix)
    }
    var suffix by remember(preferences.naming.suffix) {
        mutableStateOf(preferences.naming.suffix)
    }

    val draftConfig = NamingConfig(
        datePattern = datePattern,
        prefix = prefix,
        suffix = suffix,
    )
    val validation = remember(draftConfig) {
        FilenameGenerator.validateConfig(draftConfig)
    }

    fun tryPersistNaming(newPattern: String, newPrefix: String, newSuffix: String) {
        val candidate = NamingConfig(
            datePattern = newPattern,
            prefix = newPrefix,
            suffix = newSuffix,
        )
        if (FilenameGenerator.validateConfig(candidate).isValid) {
            onUpdateNamingConfig(candidate)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                        )
                    }
                },
                title = {
                    Text(
                        text = "设置",
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Section 1: Naming Rules
            item(key = "section_naming") {
                SettingsSectionCard(
                    title = "命名规则",
                    subtitle = "按照片内记录的原始拍摄时间生成文件名，自动保留原扩展名",
                ) {
                    // Live filename preview box
                    Surface(
                        color = if (validation.isValid) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                            Text(
                                text = if (validation.isValid) "文件名效果预览" else "命名规则有误（未保存）",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (validation.isValid) {
                                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                },
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = validation.sampleFilename ?: validation.errorMessage.orEmpty(),
                                style = if (validation.isValid) {
                                    FilenameTextStyle.copy(fontWeight = FontWeight.SemiBold)
                                } else {
                                    MaterialTheme.typography.bodySmall
                                },
                                color = if (validation.isValid) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "常用日期格式",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        NamingDefaults.PRESETS.forEach { preset ->
                            val selected = datePattern == preset.pattern
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    datePattern = preset.pattern
                                    tryPersistNaming(preset.pattern, prefix, suffix)
                                },
                                label = {
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = datePattern,
                        onValueChange = { updated ->
                            datePattern = updated
                            tryPersistNaming(updated, prefix, suffix)
                        },
                        label = { Text("自定义日期格式") },
                        supportingText = {
                            Text("支持 yyyy(年) MM(月) dd(日) HH(时) mm(分) ss(秒) SSS(毫秒)")
                        },
                        singleLine = true,
                        textStyle = FilenameTextStyle,
                        isError = !validation.isValid,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = prefix,
                            onValueChange = { updated ->
                                prefix = updated
                                tryPersistNaming(datePattern, updated, suffix)
                            },
                            label = { Text("前缀（可选）") },
                            placeholder = { Text("如 IMG_") },
                            singleLine = true,
                            textStyle = FilenameTextStyle,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        )

                        OutlinedTextField(
                            value = suffix,
                            onValueChange = { updated ->
                                suffix = updated
                                tryPersistNaming(datePattern, prefix, updated)
                            },
                            label = { Text("后缀（可选）") },
                            placeholder = { Text("如 _edit") },
                            singleLine = true,
                            textStyle = FilenameTextStyle,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Section 2: Browse Mode (remembered here, not duplicated on Home)
            item(key = "section_browse") {
                SettingsSectionCard(
                    title = "浏览方式",
                    subtitle = "切换相册后仍保持此设置，首页不重复放置切换开关",
                ) {
                    RadioOptionRow(
                        title = "最近照片",
                        description = "按拍摄时间由新到旧平铺展示，最新拍摄的排在最前面",
                        selected = preferences.browseMode == BrowseMode.RECENT,
                        onClick = { onUpdateBrowseMode(BrowseMode.RECENT) },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    RadioOptionRow(
                        title = "按日期",
                        description = "按日期分组展示，可一键全选当天所有照片",
                        selected = preferences.browseMode == BrowseMode.BY_DATE,
                        onClick = { onUpdateBrowseMode(BrowseMode.BY_DATE) },
                    )
                }
            }

            // Section 3: Save Mode (remembered here, never re-asked during operation)
            item(key = "section_save") {
                SettingsSectionCard(
                    title = "保存方式",
                    subtitle = "执行时将按已保存偏好直接处理，不再重复弹窗询问",
                ) {
                    RadioOptionRow(
                        title = "直接重命名原文件（默认）",
                        description = "直接更改原照片文件名，不占用额外存储空间",
                        selected = preferences.saveMode == SaveMode.RENAME_ORIGINAL,
                        onClick = { onUpdateSaveMode(SaveMode.RENAME_ORIGINAL) },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    RadioOptionRow(
                        title = "另存副本",
                        description = "保留原文件，在原目录按新文件名无损另存一份副本",
                        selected = preferences.saveMode == SaveMode.SAVE_COPY,
                        onClick = { onUpdateSaveMode(SaveMode.SAVE_COPY) },
                    )
                }
            }

            // Section 4: Grid Density (hard capped at max 5)
            item(key = "section_grid") {
                SettingsSectionCard(
                    title = "照片墙每行数量",
                    subtitle = "每行最多显示 5 张，默认 4 张兼顾效率与单手点按精度",
                ) {
                    val options = listOf(3, 4, 5)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        options.forEachIndexed { idx, colCount ->
                            SegmentedButton(
                                selected = preferences.safeGridColumns == colCount,
                                onClick = { onUpdateGridColumns(colCount) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = idx,
                                    count = options.size,
                                ),
                                label = { Text("${colCount} 张/行") },
                            )
                        }
                    }
                }
            }

            // Privacy & Scope Boundary Footer
            item(key = "section_privacy") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "只改文件名，不改动照片画质或拍摄时间；全程手机本地处理，不申请网络权限，绝不上传。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun RadioOptionRow(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) {
            MaterialTheme.colorScheme.surfaceContainerLowest
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        shape = RoundedCornerShape(12.dp),
        border = if (selected) {
            BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(
                selected = selected,
                onClick = onClick,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
