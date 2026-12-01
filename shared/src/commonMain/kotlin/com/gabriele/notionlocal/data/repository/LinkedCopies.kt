package com.gabriele.notionlocal.data.repository

import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.NAME_COLUMN_KEY
import com.gabriele.notionlocal.data.entity.relationConfig
import com.gabriele.notionlocal.data.entity.relationIds

/**
 * **"Link to"** (dal 01/12/2026, chiesto dall'utente: i turni di un database anche nel suo calendario
 * principale, senza riscriverli): le righe copiate in un altro database restano collegate all'originale.
 *
 * - Nel database di arrivo una colonna Relation verso quello di partenza tiene, in ogni copia, l'id della
 *   riga originale; la sua configurazione (`RelationConfig.linkedCopies`) dice da quale proprietà di là
 *   prende il valore ogni proprietà di qua.
 * - Cambiata una proprietà dell'originale, cambia nelle copie; cambiata nella copia, cambia anche
 *   nell'originale se le due sono della stessa specie ([isTwoWay]). Le altre (Name preso da una proprietà a
 *   tag, per esempio) vanno solo dall'originale alla copia. Vedi `DatabaseRepository.propagateLinks`.
 * - Eliminato l'originale, se ne vanno le copie; eliminata una copia, l'originale resta.
 * - La pagina della riga, se c'è, è la stessa: il contenuto è uno solo.
 * - Le notifiche delle date le manda solo l'originale ([linkedCopyRowIds]).
 */
class CopyLink(
    /** La colonna Relation del database di arrivo. */
    val column: DatabaseColumnEntity,
    /** Il database delle righe originali. */
    val source: String,
    /** Proprietà di qua → proprietà di là (id delle colonne, o `NAME_COLUMN_KEY`). */
    val map: Map<String, String>
)

/** La colonna di "Link to" che è, o null per una colonna qualsiasi. */
fun DatabaseColumnEntity.copyLink(): CopyLink? =
    relationConfig()?.let { config -> config.linkedCopies?.let { CopyLink(this, config.database, it) } }

/** La riga originale di una copia, dal valore della sua cella nella colonna di "Link to". */
fun copySourceRowId(cellValue: String?): String? = relationIds(cellValue).firstOrNull()

/**
 * Le proprietà che si copiano: non quelle che si calcolano o si scrivono da sole, né le Relation (puntano a
 * righe di un altro database), né le immagini (un file è di una cella sola).
 */
private val NOT_COPYABLE = setOf(
    ColumnType.RELATION, ColumnType.ROLLUP, ColumnType.FORMULA, ColumnType.BUTTON,
    ColumnType.CREATED_TIME, ColumnType.LAST_EDITED_TIME, ColumnType.IMAGE
)

fun DatabaseColumnEntity.isCopyable(): Boolean = type !in NOT_COPYABLE

/**
 * Da quali proprietà dell'originale può prendere il valore la proprietà [target] della copia (null = Name):
 * Name da qualunque proprietà (scritta come si legge); le altre da una dello stesso tipo, o un testo da Name.
 */
fun copySourceOptions(target: DatabaseColumnEntity?, sourceColumns: List<DatabaseColumnEntity>): List<String> {
    val copyable = sourceColumns.filter { it.isCopyable() }
    return when {
        target == null -> listOf(NAME_COLUMN_KEY) + copyable.map { it.id }
        target.type == ColumnType.TEXT -> listOf(NAME_COLUMN_KEY) + copyable.filter { it.type == ColumnType.TEXT }.map { it.id }
        else -> copyable.filter { it.type == target.type }.map { it.id }
    }
}

/**
 * Se la proprietà [targetKey] della copia e [sourceKey] dell'originale sono la stessa cosa, e si tengono
 * uguali nei due sensi: Name con Name o con un testo, due proprietà dello stesso tipo.
 */
fun isTwoWay(targetKey: String, sourceKey: String, columnType: (String) -> ColumnType?): Boolean {
    val target = if (targetKey == NAME_COLUMN_KEY) ColumnType.TEXT else columnType(targetKey)
    val source = if (sourceKey == NAME_COLUMN_KEY) ColumnType.TEXT else columnType(sourceKey)
    return target != null && target == source
}

/**
 * **Le proprietà della copia proposte** quando si sceglie il database: Name da Name; una colonna dallo stesso
 * nome e tipo; la data del calendario di arrivo dalla data del calendario di partenza (o dall'unica data).
 */
fun suggestCopyMap(
    sourceColumns: List<DatabaseColumnEntity>,
    targetColumns: List<DatabaseColumnEntity>,
    sourceDateColumn: String?,
    targetDateColumn: String?
): Map<String, String> = buildMap {
    put(NAME_COLUMN_KEY, NAME_COLUMN_KEY)
    val sourceDates = sourceColumns.filter { it.type == ColumnType.DATE }
    val sourceDate = sourceDates.firstOrNull { it.id == sourceDateColumn } ?: sourceDates.singleOrNull()
    val targetDates = targetColumns.filter { it.type == ColumnType.DATE }
    val targetDate = targetDates.firstOrNull { it.id == targetDateColumn } ?: targetDates.singleOrNull()
    targetColumns.filter { it.isCopyable() }.forEach { target ->
        val sameName = sourceColumns.firstOrNull {
            it.isCopyable() && it.type == target.type && it.name.trim().equals(target.name.trim(), ignoreCase = true)
        }
        val chosen = sameName ?: sourceDate?.takeIf { target.id == targetDate?.id }
        if (chosen != null) put(target.id, chosen.id)
    }
}

/** Le colonne di "Link to" di tutti i database. */
suspend fun copyLinks(db: AppDatabase): List<CopyLink> = db.databaseDao().getRelationColumns().mapNotNull { it.copyLink() }

/** Le righe che sono copie collegate: le loro date non mandano notifiche, le manda l'originale. */
suspend fun linkedCopyRowIds(db: AppDatabase): Set<String> =
    copyLinks(db).flatMapTo(HashSet()) { link ->
        db.databaseDao().getCellsForColumn(link.column.id).filter { copySourceRowId(it.value) != null }.map { it.rowId }
    }
