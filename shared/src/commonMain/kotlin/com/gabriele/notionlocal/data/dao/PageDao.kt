package com.gabriele.notionlocal.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.gabriele.notionlocal.data.entity.PageEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PageDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(page: PageEntity)

    @Update
    suspend fun update(page: PageEntity)

    @Delete
    suspend fun delete(page: PageEntity)

    @Query("SELECT * FROM pages WHERE id = :pageId")
    suspend fun getById(pageId: String): PageEntity?

    /**
     * La stessa pagina, ma **seguita nel tempo**: ogni volta che la riga
     * cambia arriva il valore nuovo.
     *
     * Serve perché la stessa pagina può stare aperta in due schermate
     * insieme — un database dentro una pagina e lo stesso database a
     * schermo intero — e ciascuna ha il suo ViewModel. Con una lettura
     * una tantum, quella rimasta indietro non solo mostrava il titolo
     * vecchio: alla prima modifica lo riscriveva nel database, e la
     * rinomina fatta nell'altra schermata spariva.
     */
    @Query("SELECT * FROM pages WHERE id = :pageId")
    fun observeById(pageId: String): Flow<PageEntity?>

    /**
     * Pagine di primo livello (radici dell'albero), ordinate manualmente.
     * Esclude le pagine create aprendo una riga di database come pagina
     * (isRowPage = 1): quelle non devono comparire come pagine radice
     * indipendenti nella Home.
     */
    @Query("SELECT * FROM pages WHERE parentId IS NULL AND isRowPage = 0 ORDER BY orderIndex ASC")
    fun getRootPages(): Flow<List<PageEntity>>

    /**
     * Sottopagine dirette di una pagina data (meccanismo legacy, non più
     * popolato dalla UI attuale ma mantenuto nello schema).
     */
    @Query("SELECT * FROM pages WHERE parentId = :parentId ORDER BY orderIndex ASC")
    fun getChildPages(parentId: String): Flow<List<PageEntity>>

    /**
     * Le pagine messe fra i preferiti, database compresi — qui un
     * database è una pagina con `isDatabase = 1`.
     *
     * **Comprese le pagine-riga**, al contrario di `getRootPages`. Là
     * l'esclusione serve a non riempire la Home di pagine che nessuno
     * ha creato apposta; qui invece nell'elenco ci finisce solo quello
     * che è stato scelto uno per uno, e una riga di database aperta
     * come pagina è una pagina come le altre.
     *
     * Quelle nel cestino no: sono state buttate, e un preferito che porta
     * a una pagina buttata sarebbe una trappola. Tornano fra i preferiti
     * da sole se vengono ripristinate, perché il segno resta.
     *
     * L'ordine lo sceglie l'elenco dei preferiti (data o titolo, nei due
     * versi), quindi qui non se ne impone nessuno.
     */
    @Query("SELECT * FROM pages WHERE isFavorite = 1 AND trashedAt IS NULL")
    fun observeFavorites(): Flow<List<PageEntity>>

    /**
     * Accende o spegne il preferito **senza riscrivere il resto della
     * riga**: la stessa pagina può stare aperta in due schermate, e
     * salvarla intera da qui rimetterebbe indietro un titolo o
     * un'impostazione cambiati nell'altra. Insieme si scrive quando è
     * successo, o si cancella togliendolo.
     */
    @Query("UPDATE pages SET isFavorite = :favorite, favoritedAt = :at WHERE id = :pageId")
    suspend fun setFavorite(pageId: String, favorite: Boolean, at: Long?)

    /** Le pagine nel cestino, dall'ultima buttata. */
    @Query("SELECT * FROM pages WHERE trashedAt IS NOT NULL ORDER BY trashedAt DESC")
    fun observeTrash(): Flow<List<PageEntity>>

    /** Le viste in più di un database, nell'ordine in cui sono nate: vedi `PageEntity.viewHostId`. */
    @Query("SELECT * FROM pages WHERE viewHostId = :hostId ORDER BY orderIndex ASC")
    fun observeViews(hostId: String): Flow<List<PageEntity>>

    @Query("SELECT * FROM pages WHERE viewHostId = :hostId ORDER BY orderIndex ASC")
    suspend fun getViewsOnce(hostId: String): List<PageEntity>

    /** Quale vista si vede adesso di un database: null = la sua. */
    @Query("UPDATE pages SET activeViewId = :viewId WHERE id = :hostId")
    suspend fun setActiveView(hostId: String, viewId: String?)

    /** Il nome della colonna Name del database: vedi `PageEntity.nameColumnTitle`. */
    @Query("UPDATE pages SET nameColumnTitle = :title WHERE id = :pageId")
    suspend fun setNameColumnTitle(pageId: String, title: String?)

    /** "Hide icon" della proprietà principale: vedi `PageEntity.hideNameIcon`. */
    @Query("UPDATE pages SET hideNameIcon = :hidden WHERE id = :pageId")
    suspend fun setHideNameIcon(pageId: String, hidden: Boolean)

    /** Dove sta la colonna Name del database: vedi `PageEntity.nameColumnOrder`. */
    @Query("UPDATE pages SET nameColumnOrder = :order WHERE id = :pageId")
    suspend fun setNameColumnOrder(pageId: String, order: Int)

    @Query("UPDATE pages SET viewName = :name WHERE id = :pageId")
    suspend fun setViewName(pageId: String, name: String?)

    /** Le viste di un database che se ne va: senza di lui non si vedrebbero da nessuna parte. */
    @Query("DELETE FROM pages WHERE viewHostId = :hostId")
    suspend fun deleteViewsOf(hostId: String)

    /** Le pagine nel cestino da prima di un certo momento: quelle da togliere per sempre. */
    @Query("SELECT id FROM pages WHERE trashedAt IS NOT NULL AND trashedAt < :before")
    suspend fun getTrashedBefore(before: Long): List<String>

    /** Tutte le pagine nel cestino. */
    @Query("SELECT id FROM pages WHERE trashedAt IS NOT NULL")
    suspend fun getAllTrashedIds(): List<String>

    /** Come `setFavorite`, e per la stessa ragione: una colonna sola per volta. */
    @Query("UPDATE pages SET isLocked = :locked WHERE id = :pageId")
    suspend fun setLocked(pageId: String, locked: Boolean)

    /** Blocca o sblocca una pagina con la password (vedi `PageEntity.isProtected`). */
    @Query("UPDATE pages SET isProtected = :locked WHERE id = :pageId")
    suspend fun setProtected(pageId: String, locked: Boolean)

    @Query("SELECT COUNT(*) FROM pages WHERE isProtected = 1")
    suspend fun countProtected(): Int

    @Query("UPDATE pages SET isViewLocked = :locked WHERE id = :pageId")
    suspend fun setViewLocked(pageId: String, locked: Boolean)

    /**
     * Solo l'inquadratura della copertina nelle schede della galleria,
     * scelta dalla galleria: la pagina può essere aperta altrove, e
     * riscriverla intera rimetterebbe indietro quello che è cambiato lì.
     */
    @Query(
        "UPDATE pages SET cardCoverScale = :scale, cardCoverOffsetX = :offsetX, " +
            "cardCoverOffsetY = :offsetY WHERE id = :pageId"
    )
    suspend fun setCardCoverTransform(pageId: String, scale: Float?, offsetX: Float?, offsetY: Float?)

    @Query("UPDATE pages SET trashedAt = :at WHERE id = :pageId")
    suspend fun setTrashedAt(pageId: String, at: Long?)

    /**
     * **L'icona intera**, emoji e immagine insieme (dal 07/10/2026, il
     * selettore delle emoji): scrive solo queste due colonne, per la stessa
     * ragione di `setFavorite`.
     */
    @Query("UPDATE pages SET icon = :icon, iconImage = :iconImage, iconSymbol = :iconSymbol WHERE id = :pageId")
    suspend fun setIcon(pageId: String, icon: String, iconImage: String?, iconSymbol: String?)

    /**
     * **Le pagine di righe che non ci sono più** (vedi
     * `PageRepository.tidyOrphanRowPages`): segnate come pagine di una riga,
     * fuori dal cestino, ma nessuna riga le apre. I template restano fuori.
     */
    @Query(
        "SELECT * FROM pages WHERE isRowPage = 1 AND isTemplate = 0 AND trashedAt IS NULL AND id NOT IN " +
            "(SELECT linkedPageId FROM database_rows WHERE linkedPageId IS NOT NULL)"
    )
    suspend fun orphanRowPages(): List<PageEntity>

    /**
     * Le immagini caricate come icona dalle pagine fuori dal cestino, le più
     * recenti prima: le "Custom" del selettore delle emoji.
     */
    @Query("SELECT iconImage FROM pages WHERE iconImage IS NOT NULL AND trashedAt IS NULL ORDER BY updatedAt DESC")
    suspend fun liveIconImages(): List<String>

    /**
     * Solo il titolo, da "Rename" nel menu di un blocco: la pagina
     * rinominata può essere aperta anche altrove, e riscriverla intera
     * rimetterebbe indietro quello che è cambiato lì.
     */
    @Query("UPDATE pages SET title = :title, updatedAt = :at WHERE id = :pageId")
    suspend fun setTitle(pageId: String, title: String, at: Long)

    /** Database semplice o no (`PageEntity.isSimpleDatabase`). Una colonna sola, come sopra. */
    @Query("UPDATE pages SET isSimpleDatabase = :simple WHERE id = :pageId")
    suspend fun setSimpleDatabase(pageId: String, simple: Boolean)

    /**
     * I database che una vista collegata può mostrare: quelli veri, non nel
     * cestino. Le viste collegate no — una vista di una vista sarebbe solo
     * un giro più lungo per arrivare allo stesso database.
     */
    @Query(
        "SELECT * FROM pages WHERE isDatabase = 1 AND trashedAt IS NULL " +
            "AND sourceDatabaseId IS NULL AND notebookSectionId IS NULL ORDER BY title COLLATE NOCASE ASC"
    )
    suspend fun getLinkableDatabases(): List<PageEntity>

    /** Le proprietà nascoste di una vista collegata. Una colonna sola, come sopra. */
    @Query("UPDATE pages SET viewHiddenColumnIds = :ids WHERE id = :pageId")
    suspend fun setViewHiddenColumns(pageId: String, ids: String?)

    /**
     * Se la pagina è quella di una riga di database. Si spegne quando la
     * pagina esce dal database con "Move to" e diventa una pagina come le
     * altre. Una colonna sola, come sopra.
     */
    @Query("UPDATE pages SET isRowPage = :rowPage WHERE id = :pageId")
    suspend fun setRowPage(pageId: String, rowPage: Boolean)

    /**
     * Ricerca full-text sul titolo delle pagine. Per la ricerca dentro
     * il contenuto dei blocchi vedi BlockDao.searchInBlocks — le due
     * vengono unite nel Repository.
     */
    @Query("SELECT * FROM pages WHERE title LIKE '%' || :query || '%'")
    suspend fun searchByTitle(query: String): List<PageEntity>

    /** Le pagine toccate per ultime, fuori dal cestino: il menu "@" prima di scrivere (dal 03/11/2026). */
    @Query("SELECT * FROM pages WHERE trashedAt IS NULL ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun recentlyUpdated(limit: Int): List<PageEntity>

    /**
     * Tutte le pagine fuori dal cestino, tranne quella principale, in ordine di
     * titolo. Quelle dei quaderni no: sono un mondo a parte.
     */
    @Query(
        "SELECT * FROM pages WHERE trashedAt IS NULL AND id != 'root' AND notebookSectionId IS NULL " +
            "AND isTemplate = 0 ORDER BY title COLLATE NOCASE ASC"
    )
    suspend fun getAllLivePages(): List<PageEntity>

    @Query("SELECT * FROM pages WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<PageEntity>

    /** Le pagine collegate dalle celle "Page link", seguite: rinominate altrove, qui si vede subito. */
    @Query("SELECT * FROM pages WHERE id IN (:ids)")
    fun observeByIds(ids: List<String>): Flow<List<PageEntity>>

    /** I template (`PageEntity.isTemplate`) fuori dal cestino, per nome. */
    @Query("SELECT * FROM pages WHERE isTemplate = 1 AND trashedAt IS NULL ORDER BY title COLLATE NOCASE ASC, createdAt ASC")
    fun observeTemplates(): Flow<List<PageEntity>>

    /** Il correttore di una pagina (vedi `PageEntity.proofingMode`): non è una modifica del contenuto, la data resta. */
    @Query("UPDATE pages SET proofingMode = :mode, proofingLanguage = :language WHERE id = :pageId")
    suspend fun setProofing(pageId: String, mode: Int, language: String?)

    @Query("UPDATE pages SET proofingIgnored = :ignored WHERE id = :pageId")
    suspend fun setProofingIgnored(pageId: String, ignored: String?)

    /** "Full or page line" di una pagina (vedi `PageEntity.fullLineMode`): come il correttore, la data resta. */
    @Query("UPDATE pages SET fullLineMode = :mode WHERE id = :pageId")
    suspend fun setFullLineMode(pageId: String, mode: Int)

    /** Il "Paragraph" di una pagina (vedi `PageParagraph`): come il correttore, la data resta. */
    @Query("UPDATE pages SET paragraphJson = :paragraphJson WHERE id = :pageId")
    suspend fun setParagraph(pageId: String, paragraphJson: String?)

    /** Tutte le pagine, anche nel cestino, i template e le viste: vedi `measurePages`. */
    @Query("SELECT * FROM pages")
    suspend fun getAllPagesOnce(): List<PageEntity>

    /** Le pagine (anche nel cestino) col "Paragraph" che contiene [marker]: vedi `PageRepository.deleteWorkspace`. */
    @Query("SELECT * FROM pages WHERE paragraphJson LIKE '%' || :marker || '%'")
    suspend fun getPagesWithParagraph(marker: String): List<PageEntity>

    /** I commenti di una pagina (vedi `PageEntity.commentsJson`): la data cambia, così la sincronizzazione li porta. */
    @Query("UPDATE pages SET commentsJson = :commentsJson, updatedAt = :now WHERE id = :pageId")
    suspend fun setComments(pageId: String, commentsJson: String?, now: Long)

    /** I post-it di una pagina (vedi `PageEntity.postItsJson`): la data cambia, così la sincronizzazione li porta. */
    @Query("UPDATE pages SET postItsJson = :postItsJson, updatedAt = :now WHERE id = :pageId")
    suspend fun setPostIts(pageId: String, postItsJson: String?, now: Long)
}
