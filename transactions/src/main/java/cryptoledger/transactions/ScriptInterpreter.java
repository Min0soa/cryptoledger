package cryptoledger.transactions;

import cryptoledger.crypto.CryptoUtils;
import java.security.PublicKey;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

/**
 * Exécution d'un script P2PKH sur une pile, en deux phases (Diapo 11, Chap. 4).
 *
 * <ol>
 *   <li>Phase 1 — scriptSig (fourni par le dépenseur) : empile {@code <signature> <pubKey>}.</li>
 *   <li>Phase 2 — scriptPubKey (fourni par le créateur de l'UTXO) :
 *       {@code OP_DUP OP_HASH160 <adresse> OP_EQUALVERIFY OP_CHECKSIG}.</li>
 * </ol>
 *
 * <p>Le script réussit si aucune opération n'échoue et si le sommet de la pile
 * vaut VRAI à la fin.</p>
 */
public final class ScriptInterpreter {

    private static final byte[] VRAI = {1};
    private static final byte[] FAUX = {};

    private ScriptInterpreter() {
    }

    /** Exécute scriptSig puis scriptPubKey ; {@code signedData} est le message signé. */
    public static boolean execute(Script scriptSig, Script scriptPubKey, byte[] signedData) {
        return execute(scriptSig, scriptPubKey, signedData, null);
    }

    /**
     * Même chose, en ajoutant à {@code trace} (si elle n'est pas nulle) l'état de la
     * pile après chaque élément. Utile pour la démonstration et le rapport.
     */
    public static boolean execute(Script scriptSig, Script scriptPubKey, byte[] signedData,
                                  List<String> trace) {
        // Comme dans Bitcoin, le scriptSig ne peut contenir que des données.
        if (!scriptSig.isPushOnly()) {
            log(trace, "ÉCHEC : le scriptSig contient une opération");
            return false;
        }

        Deque<byte[]> pile = new ArrayDeque<>();   // le sommet est le premier élément
        log(trace, "Phase 1 — scriptSig : " + scriptSig);
        if (!executer(scriptSig, pile, signedData, trace)) {
            return false;
        }
        log(trace, "Phase 2 — scriptPubKey : " + scriptPubKey);
        if (!executer(scriptPubKey, pile, signedData, trace)) {
            return false;
        }

        boolean succes = !pile.isEmpty() && estVrai(pile.peek());
        log(trace, succes ? "SUCCÈS : sommet de la pile = VRAI" : "ÉCHEC : sommet de la pile ≠ VRAI");
        return succes;
    }

    private static boolean executer(Script script, Deque<byte[]> pile, byte[] signedData,
                                    List<String> trace) {
        for (Script.Element element : script.getElements()) {
            if (!element.isOp()) {
                pile.push(element.data().clone());
                log(trace, "  push " + element + "  " + afficher(pile));
                continue;
            }
            switch (element.op()) {
                case OP_DUP -> {
                    if (pile.isEmpty()) {
                        return echec(trace, "OP_DUP sur une pile vide");
                    }
                    pile.push(pile.peek().clone());
                }
                case OP_HASH160 -> {
                    if (pile.isEmpty()) {
                        return echec(trace, "OP_HASH160 sur une pile vide");
                    }
                    // Même fonction que pour construire l'adresse (voir CryptoUtils.publicKeyHash).
                    pile.push(CryptoUtils.publicKeyHash(pile.pop()));
                }
                case OP_EQUALVERIFY -> {
                    if (pile.size() < 2) {
                        return echec(trace, "OP_EQUALVERIFY avec moins de 2 éléments");
                    }
                    if (!Arrays.equals(pile.pop(), pile.pop())) {
                        return echec(trace, "OP_EQUALVERIFY : la clé ne correspond pas à l'adresse");
                    }
                }
                case OP_CHECKSIG -> {
                    if (pile.size() < 2) {
                        return echec(trace, "OP_CHECKSIG avec moins de 2 éléments");
                    }
                    byte[] cle = pile.pop();
                    byte[] signature = pile.pop();
                    pile.push(signatureValide(signedData, signature, cle) ? VRAI : FAUX);
                }
                default -> {
                    return echec(trace, "Opération inconnue : " + element.op());
                }
            }
            log(trace, "  " + element.op() + "  " + afficher(pile));
        }
        return true;
    }

    private static boolean signatureValide(byte[] data, byte[] signature, byte[] cleEncodee) {
        try {
            PublicKey cle = CryptoUtils.publicKeyFromBytes(cleEncodee);
            return CryptoUtils.verify(data, signature, cle);
        } catch (IllegalArgumentException e) {
            return false;   // clé publique mal formée
        }
    }

    private static boolean estVrai(byte[] valeur) {
        for (byte b : valeur) {
            if (b != 0) {
                return true;
            }
        }
        return false;
    }

    private static boolean echec(List<String> trace, String raison) {
        log(trace, "ÉCHEC : " + raison);
        return false;
    }

    private static String afficher(Deque<byte[]> pile) {
        StringBuilder sb = new StringBuilder("pile = [");
        boolean premier = true;
        for (byte[] element : pile) {
            if (!premier) {
                sb.append(", ");
            }
            sb.append(Script.Element.data(element));
            premier = false;
        }
        return sb.append("] (sommet à gauche)").toString();
    }

    private static void log(List<String> trace, String ligne) {
        if (trace != null) {
            trace.add(ligne);
        }
    }
}
