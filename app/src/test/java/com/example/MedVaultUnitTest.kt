package com.example

import com.example.data.sensors.HardwareChannel
import com.example.data.sensors.HardwareSensorMonitor
import com.example.data.sensors.LiveTelemetryState
import com.example.data.vision.ExpirationDateParser
import com.example.domain.model.EnvironmentSector
import com.example.domain.model.MedicationDateUtils
import com.example.domain.model.MedicationItem
import com.example.domain.model.MedicationStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MedVaultUnitTest {

    @Test
    fun expirationDateParser_parsesStandardAndMonthYearFormats() {
        assertEquals(
            "2027-08-15",
            ExpirationDateParser.extractExpirationIso(listOf("EPINEPHRINE", "EXP 2027-08-15"))
        )
        assertEquals(
            "2028-02-29",
            ExpirationDateParser.extractExpirationIso(listOf("CEFTRIAXONE 1G", "EXP: 02/2028"))
        )
        assertEquals(
            "2027-09-30",
            ExpirationDateParser.extractExpirationIso(listOf("USE BY SEP 2027"))
        )
        assertEquals(
            "2027-11-30",
            ExpirationDateParser.extractExpirationIso(
                lines = listOf("GS1 UNIT"),
                barcodes = listOf("010123456789012817271130")
            )
        )
    }

    @Test
    fun expirationDateParser_extractsLotAndMedicationCategory() {
        val lot = ExpirationDateParser.extractLotNumber(listOf("LOT: SP-992A", "EXP 2027-05-01"))
        assertEquals("SP-992A", lot)

        val (name, category) = ExpirationDateParser.inferMedicationAndCategory(
            listOf("Potassium Iodide 130mg", "EXP 2028-01-31")
        )
        assertTrue(name.contains("Potassium Iodide", ignoreCase = true))
        assertEquals("RADIATION_COUNTERMEASURE", category)
    }

    @Test
    fun medicationItem_computesEffectiveStatusFromExpiryAndLeadDays() {
        val now = 1_700_000_000_000L
        val active = MedicationItem(
            name = "Saline",
            expiryEpochMs = now + 90L * 86_400_000L,
            alertLeadDays = 30L,
            status = MedicationStatus.ACTIVE.name
        )
        assertEquals(MedicationStatus.ACTIVE, active.effectiveStatus(now))

        val soon = active.copy(expiryEpochMs = now + 10L * 86_400_000L)
        assertEquals(MedicationStatus.EXPIRING_SOON, soon.effectiveStatus(now))

        val expired = active.copy(expiryEpochMs = now - 2L * 86_400_000L)
        assertEquals(MedicationStatus.EXPIRED, expired.effectiveStatus(now))

        val quarantined = expired.copy(status = MedicationStatus.QUARANTINED.name)
        assertEquals(MedicationStatus.QUARANTINED, quarantined.effectiveStatus(now))
    }

    @Test
    fun sensorEvaluation_flagsExcursionsOutsideSectorBounds() {
        val safeState = LiveTelemetryState(
            ambientTempC = HardwareChannel(available = true, value = 5.0),
            humidityPct = HardwareChannel(available = true, value = 40.0),
            pressureHpa = HardwareChannel(available = true, value = 1010.0),
            peakGForce = 1.2
        )
        val safeEval = HardwareSensorMonitor.evaluateAgainstSector(safeState, EnvironmentSector.BIO, null)
        assertFalse(safeEval.excursionFlag)
        assertEquals(100L, safeEval.stabilityScore)

        val breachState = safeState.copy(
            ambientTempC = HardwareChannel(available = true, value = 29.5),
            peakGForce = 6.2
        )
        val breachEval = HardwareSensorMonitor.evaluateAgainstSector(breachState, EnvironmentSector.BIO, null)
        assertTrue(breachEval.excursionFlag)
        assertTrue(breachEval.stabilityScore < 70L)
        assertNotNull(MedicationDateUtils.parseIsoDateToEpochMs("2027-06-30"))
    }
}
