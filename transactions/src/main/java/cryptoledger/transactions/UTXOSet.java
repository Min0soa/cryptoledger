package cryptoledger.transactions;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Ensemble des sorties non dépensées (UTXO).
 *
 * <p>Une transaction est valide si (énoncé, 3.2) :</p>
 * <ol type="a">
 *   <li>toutes ses entrées référencent des UTXO existants ;</li>
 *   <li>somme(entrées) ≥ somme(sorties) ;</li>
 *   <li>chaque signature est valide pour la clé publique de l'UTXO (script P2PKH).</li>
 * </ol>
 * <p>On refuse aussi une entrée utilisée deux fois dans la même transaction et les
 * sorties de montant nul. Une fois une transaction appliquée, ses UTXO disparaissent :
 * toute autre transaction qui les dépense est une double dépense et sera refusée.</p>
 *
 * <p>Les méthodes sont synchronisées, car un nœud P2P peut recevoir des
 * transactions sur plusieurs fils d'exécution.</p>
 */
public final class UTXOSet {

    /** Résultat d'une validation, avec la raison du refus pour les journaux. */
    public record ValidationResult(boolean valid, String reason) {

        static ValidationResult ok() {
            return new ValidationResult(true, "transaction valide");
        }

        static ValidationResult refus(String raison) {
            return new ValidationResult(false, raison);
        }
    }

    private final Map<OutPoint, TransactionOutput> utxos = new LinkedHashMap<>();

    public UTXOSet() {
    }

    private UTXOSet(Map<OutPoint, TransactionOutput> contenu) {
        utxos.putAll(contenu);
    }

    /** Copie indépendante (utile pour valider un bloc ou une chaîne concurrente sans toucher l'original). */
    public synchronized UTXOSet copy() {
        return new UTXOSet(utxos);
    }

    /** Publie l'état validé d'une branche sans détacher les portefeuilles de cet objet. */
    public void replaceWith(UTXOSet validated) {
        Map<OutPoint, TransactionOutput> snapshot = validated.getAll();
        synchronized (this) {
            utxos.clear();
            utxos.putAll(snapshot);
        }
    }

    // ------------------------------------------------------------------
    // Mise à jour
    // ------------------------------------------------------------------

    /**
     * Applique une transaction : retire les UTXO dépensés et ajoute les nouvelles sorties.
     * La transaction doit avoir été validée avant (voir {@link #isValid}).
     */
    public synchronized void addTransaction(Transaction tx) {
        for (TransactionInput entree : tx.getInputs()) {
            utxos.remove(entree.getOutPoint());
        }
        String id = tx.getId();
        List<TransactionOutput> sorties = tx.getOutputs();
        for (int i = 0; i < sorties.size(); i++) {
            utxos.put(new OutPoint(id, i), sorties.get(i));
        }
    }

    // ------------------------------------------------------------------
    // Validation
    // ------------------------------------------------------------------

    public synchronized boolean isValid(Transaction tx) {
        return validate(tx).valid();
    }

    /** Valide une transaction et donne la raison d'un éventuel refus. */
    public synchronized ValidationResult validate(Transaction tx) {
        try {
            return validateTransaction(tx);
        } catch (ArithmeticException e) {
            // Un total hors limites invalide le paiement sans interrompre la liaison TCP.
            return ValidationResult.refus("somme des montants trop élevée");
        }
    }

    private ValidationResult validateTransaction(Transaction tx) {
        if (tx == null) {
            return ValidationResult.refus("transaction nulle");
        }
        if (tx.getOutputs().isEmpty()) {
            return ValidationResult.refus("aucune sortie");
        }
        for (TransactionOutput sortie : tx.getOutputs()) {
            if (sortie.getAmount() <= 0) {
                return ValidationResult.refus("sortie de montant nul ou négatif");
            }
        }

        // La coinbase crée de la monnaie : le montant de la récompense est vérifié
        // par le consensus (module 4), pas ici.
        if (tx.isCoinbase()) {
            return ValidationResult.ok();
        }
        if (tx.getInputs().isEmpty()) {
            return ValidationResult.refus("aucune entrée");
        }

        byte[] donneesSignees = tx.getSigningData();
        Set<OutPoint> dejaUtilises = new HashSet<>();
        long totalEntrees = 0;

        for (TransactionInput entree : tx.getInputs()) {
            OutPoint ref = entree.getOutPoint();

            // Même UTXO utilisé deux fois dans la même transaction.
            if (!dejaUtilises.add(ref)) {
                return ValidationResult.refus("UTXO " + ref + " utilisé deux fois dans la transaction");
            }
            // a) L'UTXO doit exister (sinon : inconnu ou déjà dépensé → double dépense).
            TransactionOutput utxo = utxos.get(ref);
            if (utxo == null) {
                return ValidationResult.refus("UTXO " + ref + " inexistant ou déjà dépensé (double dépense)");
            }
            // c) Signature : exécution du script P2PKH.
            boolean scriptValide;
            try {
                scriptValide = ScriptInterpreter.execute(
                        entree.getScriptSig(), utxo.getScriptPubKey(), donneesSignees);
            } catch (IllegalArgumentException e) {
                scriptValide = false;   // adresse de l'UTXO mal formée
            }
            if (!scriptValide) {
                return ValidationResult.refus("signature invalide pour l'UTXO " + ref);
            }
            totalEntrees = Math.addExact(totalEntrees, utxo.getAmount());
        }

        // b) On ne peut pas dépenser plus que ce que l'on possède.
        long totalSorties = tx.getOutputTotal();
        if (totalEntrees < totalSorties) {
            return ValidationResult.refus("sorties (" + Transaction.formatBtc(totalSorties)
                    + ") supérieures aux entrées (" + Transaction.formatBtc(totalEntrees) + ")");
        }
        return ValidationResult.ok();
    }

    /** Frais de la transaction : somme(entrées) − somme(sorties). Zéro pour une coinbase. */
    public synchronized long getFee(Transaction tx) {
        if (tx.isCoinbase()) {
            return 0;
        }
        long totalEntrees = 0;
        for (TransactionInput entree : tx.getInputs()) {
            TransactionOutput utxo = utxos.get(entree.getOutPoint());
            if (utxo == null) {
                throw new IllegalArgumentException("UTXO introuvable : " + entree.getOutPoint());
            }
            totalEntrees = Math.addExact(totalEntrees, utxo.getAmount());
        }
        return totalEntrees - tx.getOutputTotal();
    }

    // ------------------------------------------------------------------
    // Consultation (utilisée par le portefeuille)
    // ------------------------------------------------------------------

    public synchronized TransactionOutput get(OutPoint outPoint) {
        return utxos.get(outPoint);
    }

    public synchronized boolean contains(OutPoint outPoint) {
        return utxos.containsKey(outPoint);
    }

    public synchronized int size() {
        return utxos.size();
    }

    /** Tous les UTXO appartenant à une adresse. */
    public synchronized Map<OutPoint, TransactionOutput> getUTXOsFor(String address) {
        Map<OutPoint, TransactionOutput> resultat = new LinkedHashMap<>();
        utxos.forEach((ref, sortie) -> {
            if (sortie.getAddress().equals(address)) {
                resultat.put(ref, sortie);
            }
        });
        return resultat;
    }

    /** Solde d'une adresse, en satoshis. */
    public synchronized long getBalance(String address) {
        long total = 0;
        for (TransactionOutput sortie : utxos.values()) {
            if (sortie.getAddress().equals(address)) {
                total = Math.addExact(total, sortie.getAmount());
            }
        }
        return total;
    }

    /** Vue en lecture seule de tous les UTXO. */
    public synchronized Map<OutPoint, TransactionOutput> getAll() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(utxos));
    }
}
