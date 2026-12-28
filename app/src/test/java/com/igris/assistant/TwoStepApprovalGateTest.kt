package com.igris.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class TwoStepApprovalGateTest {
    @Test fun requiresTwoSeparateConfirmations() {
        val gate = TwoStepApprovalGate()
        gate.begin("Place order: sample item")
        assertEquals(TwoStepApprovalGate.Stage.FIRST_CONFIRMATION_REQUIRED, gate.stage)
        assertNull(gate.consumeApproval())
        assertEquals(TwoStepApprovalGate.Stage.SECOND_CONFIRMATION_REQUIRED, gate.confirm())
        assertNull(gate.consumeApproval())
        assertEquals(TwoStepApprovalGate.Stage.APPROVED, gate.confirm())
        assertNotNull(gate.consumeApproval())
        assertEquals(TwoStepApprovalGate.Stage.IDLE, gate.stage)
    }

    @Test fun cancellationResetsPendingAction() {
        val gate = TwoStepApprovalGate()
        gate.begin("Delete item")
        gate.cancel()
        assertEquals(TwoStepApprovalGate.Stage.IDLE, gate.stage)
        assertNull(gate.pendingDescription)
    }
}
