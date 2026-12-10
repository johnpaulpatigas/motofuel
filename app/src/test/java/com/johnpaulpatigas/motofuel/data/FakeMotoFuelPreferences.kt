package com.johnpaulpatigas.motofuel.data

import com.johnpaulpatigas.motofuel.data.local.MotoFuelPreferences
import com.johnpaulpatigas.motofuel.data.model.AppTheme

class FakeMotoFuelPreferences(
    override var appTheme: AppTheme = AppTheme.DARK,
    override var tankCapacityLiters: Double = 0.0,
    override var targetKmLiters: Double = 0.0
) : MotoFuelPreferences