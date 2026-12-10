package com.johnpaulpatigas.motofuel.data

import com.johnpaulpatigas.motofuel.data.local.DataExporter
import com.johnpaulpatigas.motofuel.data.local.UnsupportedBackupSchemaException
import com.johnpaulpatigas.motofuel.data.local.MotoFuelSettingsBackupDto
import com.johnpaulpatigas.motofuel.data.local.RefuelingEntity
import com.johnpaulpatigas.motofuel.data.model.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DataExporterTest {

    @Test
    fun `exportBackup and parseBackup roundtrip preserves entity values`() {
        val original = listOf(
            RefuelingEntity(id = 1, odometerKm = 1000.0, litersAdded = 10.0, timestamp = 1000000L),
            RefuelingEntity(id = 2, odometerKm = 1250.0, litersAdded = 8.5, timestamp = 2000000L)
        )

        val json = DataExporter.exportBackup(original, settings = null)
        assertTrue(json.contains("\"schemaVersion\""))
        assertTrue(json.contains("1000.0"))

        val parsed = DataExporter.parseBackup(json)
        assertEquals(2, parsed.records.size)
        assertEquals(1000.0, parsed.records[0].odometerKm, 0.001)
        assertEquals(10.0, parsed.records[0].litersAdded, 0.001)
        assertEquals(1250.0, parsed.records[1].odometerKm, 0.001)
        assertEquals(8.5, parsed.records[1].litersAdded, 0.001)
    }

    @Test
    fun `parseBackup resolves same-odometer ties using timestamp ascending`() {
        val sameOdometer = 1200.0
        val original = listOf(
            RefuelingEntity(id = 2, odometerKm = sameOdometer, litersAdded = 5.0, timestamp = 2000000L),
            RefuelingEntity(id = 1, odometerKm = sameOdometer, litersAdded = 8.0, timestamp = 1000000L)
        )

        val json = DataExporter.exportBackup(original, settings = null)
        val parsed = DataExporter.parseBackup(json)

        assertEquals(2, parsed.records.size)
        assertEquals(1000000L, parsed.records[0].timestamp)
        assertEquals(2000000L, parsed.records[1].timestamp)
    }

    @Test
    fun `parseBackup orders by odometer ascending regardless of timestamp`() {
        val original = listOf(
            RefuelingEntity(id = 1, odometerKm = 2000.0, litersAdded = 5.0, timestamp = 1000L),
            RefuelingEntity(id = 2, odometerKm = 1000.0, litersAdded = 8.0, timestamp = 2000L)
        )

        val json = DataExporter.exportBackup(original, settings = null)
        val parsed = DataExporter.parseBackup(json)

        assertEquals(2, parsed.records.size)
        assertEquals(1000.0, parsed.records[0].odometerKm, 0.001)
        assertEquals(2000.0, parsed.records[1].odometerKm, 0.001)
    }

    @Test
    fun `parseBackup restores settings in schema v2 backup`() {
        val original = listOf(
            RefuelingEntity(odometerKm = 1000.0, litersAdded = 10.0, timestamp = 1L)
        )
        val settings = MotoFuelSettingsBackupDto(
            appTheme = AppTheme.DARK.name,
            tankCapacityLiters = 15.0,
            targetKmLiters = 40.0
        )

        val json = DataExporter.exportBackup(original, settings)
        val parsed = DataExporter.parseBackup(json)

        assertNotNull(parsed.settings)
        assertEquals(AppTheme.DARK, parsed.settings?.appTheme)
        assertEquals(15.0, parsed.settings?.tankCapacityLiters!!, 0.001)
        assertEquals(40.0, parsed.settings?.targetKmLiters!!, 0.001)
    }

    @Test(expected = UnsupportedBackupSchemaException::class)
    fun `parseBackup rejects unsupported schema version`() {
        val json = """
            {
              "schemaVersion": 99,
              "records": [
                {"odometerKm": 1000.0, "litersAdded": 10.0, "timestamp": 1000}
              ]
            }
        """.trimIndent()

        DataExporter.parseBackup(json)
    }

    @Test
    fun `parseBackup accepts legacy JSON array of records`() {
        val legacyJson = """
            [
              {"id": 1, "odometerKm": 1000.0, "litersAdded": 10.0, "timestamp": 1000},
              {"id": 2, "odometerKm": 1200.0, "litersAdded": 5.0, "timestamp": 2000}
            ]
        """.trimIndent()

        val parsed = DataExporter.parseBackup(legacyJson)

        assertEquals(2, parsed.records.size)
        assertEquals(null, parsed.settings)
        assertEquals(1000.0, parsed.records[0].odometerKm, 0.001)
        assertEquals(1200.0, parsed.records[1].odometerKm, 0.001)
    }
}