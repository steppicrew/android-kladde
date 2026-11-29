package de.steppicrew.kladde

import de.steppicrew.adx.AdxDelete
import de.steppicrew.adx.AdxUpsert
import de.steppicrew.adx.receiver.AdxBusyException
import de.steppicrew.adx.receiver.AdxConsent
import de.steppicrew.adx.receiver.AdxStore
import de.steppicrew.adx.receiver.AdxStreamGrant
import de.steppicrew.kladde.model.VaultLock

/**
 * ADX needs its store when the app starts, but the store's repositories open the database, which
 * a locked vault can't: the real store is made on first use, and while locked senders get BUSY.
 */
class DeferredAdxStore(
    private val vault: VaultLock,
    create: () -> AdxStore,
) : AdxStore {
    private val store by lazy(create)

    private fun store(): AdxStore {
        if (!vault.isUnlocked) throw AdxBusyException("vault locked")
        return store
    }

    override fun currentRev(
        sender: AdxConsent,
        stream: AdxStreamGrant,
        id: String,
    ): Long? = store().currentRev(sender, stream, id)

    override fun upsert(
        sender: AdxConsent,
        stream: AdxStreamGrant,
        op: AdxUpsert,
    ) = store().upsert(sender, stream, op)

    override fun delete(
        sender: AdxConsent,
        stream: AdxStreamGrant,
        op: AdxDelete,
    ) = store().delete(sender, stream, op)

    override fun describe(
        sender: AdxConsent,
        stream: AdxStreamGrant,
    ) = store().describe(sender, stream)
}
