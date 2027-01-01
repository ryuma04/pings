package com.pings.app.core

import com.pings.app.model.EmergencyRecord
import com.pings.app.model.PriorityClassifier
import com.pings.app.model.RecordStatus
import com.pings.app.model.SyncState

/**
 * Conflict-safe CRDT / versioned LWW merge engine for emergency records.
 * Guarantees:
 * - Duplicate deliveries of the same (recordId, version) are dropped.
 * - Terminal states (FULFILLED, CANCELLED) dominate stale OPEN/CLAIMED updates.
 * - CLAIMED beats OPEN when versions tie or advance.
 * - CRITICAL priority is never downgraded.
 * - SYNCED state sticks once accepted by the cloud gateway for that version.
 */
object RecordMergeEngine {

    data class MergeResult(
        val record: EmergencyRecord,
        val changed: Boolean,
        val reason: String
    )

    fun merge(existing: EmergencyRecord?, incoming: EmergencyRecord): MergeResult {
        if (existing == null) {
            return MergeResult(incoming, changed = true, reason = "NEW")
        }
        if (existing.recordId != incoming.recordId) {
            return MergeResult(existing, changed = false, reason = "MISMATCH")
        }

        val mergedPriority = PriorityClassifier.mergePriority(existing.priority, incoming.priority)
        val longestPath = if (incoming.relayPath.size >= existing.relayPath.size) {
            incoming.relayPath
        } else {
            existing.relayPath
        }

        // Exact duplicate version: only upgrade priority/syncState/hop path if strictly better
        if (incoming.version == existing.version && incoming.status == existing.status) {
            val upgradeSync = incoming.syncState == SyncState.SYNCED && existing.syncState != SyncState.SYNCED
            val upgradePriority = mergedPriority != existing.priority
            return if (upgradeSync || upgradePriority) {
                MergeResult(
                    existing.copy(
                        priority = mergedPriority,
                        syncState = if (upgradeSync) SyncState.SYNCED else existing.syncState,
                        relayPath = longestPath
                    ),
                    changed = true,
                    reason = if (upgradeSync) "MARK_SYNCED" else "PRIORITY_ESCALATED"
                )
            } else {
                MergeResult(existing, changed = false, reason = "DUPLICATE")
            }
        }

        // Terminal states cannot be reverted to OPEN/CLAIMED
        if (existing.status.isTerminal && !incoming.status.isTerminal) {
            return MergeResult(
                existing.copy(priority = mergedPriority, relayPath = longestPath),
                changed = mergedPriority != existing.priority,
                reason = "TERMINAL_HELD"
            )
        }
        if (incoming.status.isTerminal && !existing.status.isTerminal) {
            return MergeResult(
                incoming.copy(
                    priority = mergedPriority,
                    relayPath = longestPath,
                    version = maxOf(incoming.version, existing.version)
                ),
                changed = true,
                reason = "TERMINAL_WIN"
            )
        }

        val incomingWins = when {
            incoming.version != existing.version -> incoming.version > existing.version
            incoming.status == RecordStatus.CLAIMED && existing.status == RecordStatus.OPEN -> true
            existing.status == RecordStatus.CLAIMED && incoming.status == RecordStatus.OPEN -> false
            incoming.updatedAt != existing.updatedAt -> incoming.updatedAt > existing.updatedAt
            else -> incoming.originNodeId > existing.originNodeId
        }

        return if (incomingWins) {
            // If a newer local/relayed edit supersedes an older synced version, mark it needing re-sync
            val nextSync = when {
                incoming.syncState == SyncState.SYNCED -> SyncState.SYNCED
                incoming.version > existing.version || incoming.status != existing.status -> incoming.syncState
                else -> existing.syncState
            }
            MergeResult(
                incoming.copy(
                    priority = mergedPriority,
                    relayPath = longestPath,
                    syncState = nextSync
                ),
                changed = true,
                reason = "UPDATED_V${incoming.version}"
            )
        } else {
            MergeResult(
                existing.copy(priority = mergedPriority, relayPath = longestPath),
                changed = mergedPriority != existing.priority,
                reason = "STALE_IGNORED"
            )
        }
    }
}
