/**
 * Module 4 — Consensus et minage (preuve de travail, ajustement de la difficulté,
 * double dépense). Partie de Zineb : à compléter.
 *
 * <p>Points d'accroche prévus dans les modules 2 et 3 :</p>
 * <ul>
 *   <li>{@code Block.computeHash()} = SHA-256(SHA-256(en-tête)) : condition de PoW ;</li>
 *   <li>{@code BlockHeader.setNonce(long)} et {@code getDifficulty()} pour le minage ;</li>
 *   <li>{@code Blockchain.isValidChain(List)} pour vérifier une chaîne concurrente ;</li>
 *   <li>{@code Transaction.coinbase(adresse, montant, hauteur)} pour la récompense ;</li>
 *   <li>{@code UTXOSet.copy()} pour valider un bloc sans modifier l'état courant.</li>
 * </ul>
 */
package cryptoledger.consensus;
