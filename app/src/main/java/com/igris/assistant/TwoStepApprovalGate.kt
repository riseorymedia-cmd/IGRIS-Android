package com.igris.assistant

/**
 * Two independent confirmations are required before a future high-impact adapter
 * may proceed. This class does not itself perform payments, purchases or deletion.
 */
class TwoStepApprovalGate {
    enum class Stage { IDLE, FIRST_CONFIRMATION_REQUIRED, SECOND_CONFIRMATION_REQUIRED, APPROVED }

    var stage: Stage = Stage.IDLE
        private set
    var pendingDescription: String? = null
        private set

    fun begin(description: String) {
        require(description.isNotBlank()) { "An action description is required." }
        pendingDescription = description
        stage = Stage.FIRST_CONFIRMATION_REQUIRED
    }

    fun confirm(): Stage {
        stage = when (stage) {
            Stage.FIRST_CONFIRMATION_REQUIRED -> Stage.SECOND_CONFIRMATION_REQUIRED
            Stage.SECOND_CONFIRMATION_REQUIRED -> Stage.APPROVED
            else -> stage
        }
        return stage
    }

    fun cancel() {
        pendingDescription = null
        stage = Stage.IDLE
    }

    fun consumeApproval(): String? {
        if (stage != Stage.APPROVED) return null
        val description = pendingDescription
        cancel()
        return description
    }
}
