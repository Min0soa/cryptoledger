package cryptoledger.wallet;

import cryptoledger.transactions.Transaction;

/**
 * Point de contact entre le portefeuille et le réseau P2P.
 *
 * <p>Le nœud P2P (module 5.1) fournit l'implémentation, par exemple
 * {@code wallet.setBroadcaster(node::broadcastTransaction)}. Le portefeuille
 * n'a ainsi pas besoin de connaître les sockets.</p>
 */
@FunctionalInterface
public interface TransactionBroadcaster {

    /** Diffuse la transaction aux pairs (protocole gossip). */
    void broadcast(Transaction tx);
}
