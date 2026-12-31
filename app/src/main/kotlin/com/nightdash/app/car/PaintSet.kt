package com.nightdash.app.car

/**
 * One paint option listed in assets/cars/<id>/car.json.
 */
data class PaintSet(
    val id: String,
    val label: String,
    val swatchColor: Int,
    val file: String
)
