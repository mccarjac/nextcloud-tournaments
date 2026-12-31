package io.github.mccarjac.tournaments.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Mirrors the arrays built by lib/Service/TournamentService.php and lib/Db/*.php.

object Format {
    const val SINGLE = "single"
    const val DOUBLE = "double"
    const val ROUND_ROBIN = "round_robin"
    val all = listOf(SINGLE, DOUBLE, ROUND_ROBIN)
}

object Status {
    const val DRAFT = "draft"
    const val RUNNING = "running"
    const val FINISHED = "finished"
}

object Permission {
    const val VIEW = "view"
    const val EDIT = "edit"
    const val OWNER = "owner"
}

object Kind {
    const val USER = "user"
    const val GROUP = "group"
    const val TEAM = "team"
    const val GUEST = "guest"
}

@Serializable
data class TournamentSummary(
    val id: Long,
    val name: String,
    val format: String,
    val status: String,
    val owner: String = "",
    val ownerName: String = "",
    val permission: String = Permission.VIEW,
    val updatedAt: Long = 0,
)

@Serializable
data class Points(val win: Int = 3, val draw: Int = 1, val loss: Int = 0)

@Serializable
data class TournamentOptions(
    @SerialName("third_place") val thirdPlace: Boolean = false,
    @SerialName("grand_final_reset") val grandFinalReset: Boolean = true,
    @SerialName("rr_legs") val legs: Int = 1,
    val points: Points = Points(),
)

@Serializable
data class Tournament(
    val id: Long,
    val name: String,
    val description: String = "",
    val format: String,
    val status: String,
    val options: TournamentOptions = TournamentOptions(),
    val owner: String = "",
    val ownerName: String = "",
    val permission: String = Permission.VIEW,
    val updatedAt: Long = 0,
    /** Only sent to editors and the owner. */
    val publicToken: String? = null,
) {
    val isOwner get() = permission == Permission.OWNER
    val canEdit get() = isOwner || permission == Permission.EDIT

    fun summary() = TournamentSummary(id, name, format, status, owner, ownerName, permission, updatedAt)
}

@Serializable
data class Participant(
    val id: Long,
    val kind: String = Kind.GUEST,
    val ref: String? = null,
    val displayName: String,
    val seed: Int = 0,
    val members: List<String> = emptyList(),
)

@Serializable
data class Match(
    val id: Long,
    val key: String,
    /** W, L, GF, GF2, P3 or RR. */
    val bracket: String,
    val round: Int,
    val position: Int,
    val status: String,
    val a: Long? = null,
    val b: Long? = null,
    val aEmpty: Boolean = false,
    val bEmpty: Boolean = false,
    val scoreA: Int? = null,
    val scoreB: Int? = null,
    val winner: Long? = null,
    /** Where the slot is filled from, as "matchKey:win", "matchKey:lose" or "matchKey:reset". */
    val aFrom: String? = null,
    val bFrom: String? = null,
) {
    val isVoid get() = status == "void"
    val isBye get() = status == "bye"
    val isDone get() = status == "done"
    val canReport get() = status == "ready" || isDone
    val allowsDraw get() = bracket == "RR"
}

/** One standings row; round robin and elimination fill different fields. */
@Serializable
data class Standing(
    val id: Long,
    val rank: Int? = null,
    val played: Int = 0,
    val won: Int = 0,
    val drawn: Int = 0,
    val lost: Int = 0,
    @SerialName("for") val scored: Int = 0,
    val against: Int = 0,
    val diff: Int = 0,
    val points: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
)

@Serializable
data class Share(
    val id: Long,
    val type: String,
    val with: String,
    val displayName: String,
    val permission: String,
)

/** Everything needed to draw one tournament. */
@Serializable
data class TournamentDetail(
    val tournament: Tournament,
    val participants: List<Participant> = emptyList(),
    val matches: List<Match> = emptyList(),
    val standings: List<Standing> = emptyList(),
    val champion: Long? = null,
    /** Only sent to the owner. */
    val shares: List<Share> = emptyList(),
) {
    val names: Map<Long, String> by lazy { participants.associate { it.id to it.displayName } }
}

@Serializable
data class DirectoryEntry(val kind: String, val ref: String, val displayName: String)
