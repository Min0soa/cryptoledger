package cryptoledger.blockchain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Chaîne de blocs reliés par des pointeurs de hachage.
 *
 * <p><b>Propriété tamper-evident.</b> Chaque bloc contient le hachage du bloc
 * précédent et la racine de Merkle de ses transactions. Si on modifie une
 * transaction d'un bloc passé :</p>
 * <ul>
 *   <li>la racine de Merkle de ce bloc ne correspond plus ;</li>
 *   <li>si l'attaquant corrige aussi la racine dans l'en-tête, le hachage du bloc
 *       change et le « previousHash » du bloc suivant ne correspond plus.</li>
 * </ul>
 * <p>Dans les deux cas, {@link #isValid()} détecte la modification.</p>
 *
 * <p>Cette classe vérifie la structure de la chaîne. La preuve de travail et la
 * règle de la chaîne la plus longue relèvent du module 4 (consensus).</p>
 */
public final class Blockchain {

    private final List<Block> blocs = new ArrayList<>();

    /**
     * Ajoute un bloc à la fin de la chaîne s'il est bien relié au dernier bloc
     * (ou s'il est un genesis, pour une chaîne vide) et si sa racine de Merkle est correcte.
     *
     * @return true si le bloc a été ajouté, false s'il a été refusé
     */
    public synchronized boolean addBlock(Block b) {
        if (b == null || !b.hasValidMerkleRoot()) {
            return false;
        }
        String attendu = blocs.isEmpty() ? Block.ZERO_HASH : getLatestBlock().computeHash();
        if (!attendu.equals(b.getHeader().getPreviousHash())) {
            return false;
        }
        blocs.add(b);
        return true;
    }

    /** Vrai si toute la chaîne est intacte. */
    public synchronized boolean isValid() {
        return findFirstInvalidBlock(blocs) < 0;
    }

    /** Vérifie une liste de blocs quelconque (par exemple une chaîne reçue d'un pair). */
    public static boolean isValidChain(List<Block> chaine) {
        return findFirstInvalidBlock(chaine) < 0;
    }

    /** Hauteur du premier bloc invalide, ou -1 si la chaîne est valide. */
    public synchronized int findFirstInvalidBlock() {
        return findFirstInvalidBlock(blocs);
    }

    private static int findFirstInvalidBlock(List<Block> chaine) {
        for (int hauteur = 0; hauteur < chaine.size(); hauteur++) {
            Block bloc = chaine.get(hauteur);
            // 1. Les transactions doivent correspondre à la racine de Merkle de l'en-tête.
            if (!bloc.hasValidMerkleRoot()) {
                return hauteur;
            }
            // 2. Le pointeur de hachage doit désigner le bloc précédent.
            String attendu = (hauteur == 0) ? Block.ZERO_HASH : chaine.get(hauteur - 1).computeHash();
            if (!attendu.equals(bloc.getHeader().getPreviousHash())) {
                return hauteur;
            }
        }
        return -1;
    }

    /** Bloc à la hauteur donnée (0 = genesis). */
    public synchronized Block getBlock(int height) {
        return blocs.get(height);
    }

    /** Dernier bloc, ou null si la chaîne est vide. */
    public synchronized Block getLatestBlock() {
        return blocs.isEmpty() ? null : blocs.get(blocs.size() - 1);
    }

    /** Nombre de blocs dans la chaîne. */
    public synchronized int size() {
        return blocs.size();
    }

    /** Copie en lecture seule des blocs (pour la synchronisation entre nœuds). */
    public synchronized List<Block> getBlocks() {
        return Collections.unmodifiableList(new ArrayList<>(blocs));
    }
}
