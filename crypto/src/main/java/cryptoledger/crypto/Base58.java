package cryptoledger.crypto;

import java.math.BigInteger;
import java.util.Arrays;

/**
 * Encodage Base58 utilisé par Bitcoin pour les adresses.
 *
 * <p>L'alphabet retire les caractères faciles à confondre (0, O, I et l).
 * Chaque octet nul en tête est représenté par le caractère « 1 ».
 * Implémentation maison : aucune bibliothèque Bitcoin externe n'est permise.</p>
 */
public final class Base58 {

    private static final String ALPHABET =
            "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
    private static final BigInteger BASE = BigInteger.valueOf(58);

    private Base58() {
        // Classe utilitaire : pas d'instance.
    }

    /** Encode des octets en chaîne Base58. */
    public static String encode(byte[] data) {
        // 1. Compter les octets nuls en tête (ils deviennent des « 1 »).
        int zerosEnTete = 0;
        while (zerosEnTete < data.length && data[zerosEnTete] == 0) {
            zerosEnTete++;
        }

        // 2. Convertir le reste en nombre, puis en base 58.
        BigInteger valeur = new BigInteger(1, data);
        StringBuilder resultat = new StringBuilder();
        while (valeur.signum() > 0) {
            BigInteger[] divisionReste = valeur.divideAndRemainder(BASE);
            resultat.append(ALPHABET.charAt(divisionReste[1].intValue()));
            valeur = divisionReste[0];
        }

        // 3. Ajouter un « 1 » par octet nul, puis inverser (chiffres de poids fort d'abord).
        resultat.append("1".repeat(zerosEnTete));
        return resultat.reverse().toString();
    }

    /** Décode une chaîne Base58 en octets. */
    public static byte[] decode(String texte) {
        if (texte == null || texte.isEmpty()) {
            throw new IllegalArgumentException("Chaîne Base58 vide.");
        }

        // 1. Reconstituer le nombre à partir des chiffres en base 58.
        BigInteger valeur = BigInteger.ZERO;
        for (char c : texte.toCharArray()) {
            int chiffre = ALPHABET.indexOf(c);
            if (chiffre < 0) {
                throw new IllegalArgumentException("Caractère Base58 invalide : " + c);
            }
            valeur = valeur.multiply(BASE).add(BigInteger.valueOf(chiffre));
        }

        // 2. Retirer l'octet de signe ajouté par BigInteger s'il y en a un.
        byte[] octets = valeur.toByteArray();
        if (octets.length > 1 && octets[0] == 0) {
            octets = Arrays.copyOfRange(octets, 1, octets.length);
        }
        if (valeur.signum() == 0) {
            octets = new byte[0];
        }

        // 3. Rétablir les octets nuls en tête (un par « 1 » initial).
        int unsEnTete = 0;
        while (unsEnTete < texte.length() && texte.charAt(unsEnTete) == '1') {
            unsEnTete++;
        }
        byte[] resultat = new byte[unsEnTete + octets.length];
        System.arraycopy(octets, 0, resultat, unsEnTete, octets.length);
        return resultat;
    }
}
