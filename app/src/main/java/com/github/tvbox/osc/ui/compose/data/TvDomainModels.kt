package com.github.tvbox.osc.ui.compose.data

data class CategoryFilterOption(
    val displayName: String,
    val machineValue: String,
)

data class CategoryFilterDimension(
    val key: String,
    val name: String,
    val options: List<CategoryFilterOption>,
)

data class CategoryTabModel(
    val id: String,
    val name: String,
    val filters: List<CategoryFilterDimension> = emptyList(),
)
