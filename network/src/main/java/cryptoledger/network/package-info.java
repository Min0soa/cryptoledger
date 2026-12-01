/**
 * Module 5.1 — Nœuds P2P et protocole gossip. Partie de Zineb : à compléter.
 *
 * <p>Le portefeuille ({@code cryptoledger.wallet.Wallet}) est déjà prêt. Pour le
 * relier au nœud : {@code wallet.setBroadcaster(tx -> node.broadcastTransaction(tx));}
 * Les classes Transaction, Block et BlockHeader sont {@code Serializable} pour
 * l'envoi par TCP (ObjectOutputStream), si ce format est retenu.</p>
 */
package cryptoledger.network;
