package cryptoledger.crypto;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Démonstration des 6 propriétés de SHA-256 vues au cours (Chap. 2).
 *
 * <p>Lancer : {@code mvn -q -pl crypto exec:java -Dexec.mainClass=cryptoledger.crypto.HashPropertiesDemo}</p>
 *
 * <p>La résistance aux collisions et à la préimage ne peuvent pas être
 * « prouvées » par un programme : on montre plutôt que l'effort de recherche
 * croît de façon exponentielle avec le nombre de bits à trouver.</p>
 */
public final class HashPropertiesDemo {

    private HashPropertiesDemo() {
    }

    public static void main(String[] args) {
        System.out.println("=== Propriétés de SHA-256 ===\n");

        // 1. Entrée de taille variable et 2. sortie de taille fixe.
        System.out.println("1-2. Entrée variable, sortie fixe (256 bits = 64 caractères hex) :");
        for (String entree : new String[]{"", "a", "CryptoLedger", "x".repeat(10_000)}) {
            String h = CryptoUtils.sha256Hex(entree);
            System.out.printf("   entrée de %5d caractères -> %s (%d caractères)%n",
                    entree.length(), h, h.length());
        }

        // 3. Déterminisme.
        System.out.println("\n3. Déterminisme : même entrée, même condensé");
        System.out.println("   " + CryptoUtils.sha256Hex("IFT605"));
        System.out.println("   " + CryptoUtils.sha256Hex("IFT605"));

        // 6. Effet avalanche (présenté avant les recherches, plus longues).
        String h1 = CryptoUtils.sha256Hex("IFT605");
        String h2 = CryptoUtils.sha256Hex("IFT606");
        System.out.println("\n6. Effet avalanche : un seul caractère modifié");
        System.out.println("   IFT605 -> " + h1);
        System.out.println("   IFT606 -> " + h2);
        System.out.printf("   bits différents : %d / 256%n", bitsDifferents(
                CryptoUtils.fromHex(h1), CryptoUtils.fromHex(h2)));

        // 4. Résistance aux collisions.
        System.out.println("\n4. Résistance aux collisions :");
        System.out.printf("   condensés complets distincts sur 100 000 entrées : %b%n",
                aucuneCollision(100_000));
        for (int bits : new int[]{8, 16, 24}) {
            // Moyenne sur 20 recherches pour lisser le hasard.
            long total = 0;
            for (int serie = 0; serie < 20; serie++) {
                total += essaisAvantCollision(bits, serie);
            }
            System.out.printf("   collision sur les %2d premiers bits : %,d essais en moyenne%n",
                    bits, total / 20);
        }
        System.out.println("   -> environ 2^(n/2) essais : 2^128 pour les 256 bits complets.");

        // 5. Résistance à la préimage (et puzzle-friendliness).
        System.out.println("\n5. Résistance à la préimage : trouver x tel que SHA-256(x)"
                + " commence par k zéros hex");
        for (int k = 1; k <= 5; k++) {
            System.out.printf("   k = %d : %,d essais%n", k, essaisPrefixe(k));
        }
        System.out.println("   -> environ 16^k essais : aucune méthode plus rapide que la force brute.");
    }

    /** Nombre de bits différents entre deux tableaux de même taille. */
    public static int bitsDifferents(byte[] a, byte[] b) {
        int total = 0;
        for (int i = 0; i < a.length; i++) {
            total += Integer.bitCount((a[i] ^ b[i]) & 0xFF);
        }
        return total;
    }

    /** Vérifie qu'aucune collision n'apparaît parmi n entrées distinctes. */
    public static boolean aucuneCollision(int n) {
        Set<String> vus = new HashSet<>();
        for (int i = 0; i < n; i++) {
            if (!vus.add(CryptoUtils.sha256Hex("message-" + i))) {
                return false;
            }
        }
        return true;
    }

    /** Nombre d'essais avant une collision sur les {@code bits} premiers bits (paradoxe des anniversaires). */
    public static long essaisAvantCollision(int bits, int serie) {
        Map<Long, Integer> vus = new HashMap<>();
        for (int i = 0; ; i++) {
            byte[] entree = ("serie" + serie + "-x" + i).getBytes(StandardCharsets.UTF_8);
            long prefixe = prefixeEnBits(CryptoUtils.sha256(entree), bits);
            if (vus.putIfAbsent(prefixe, i) != null) {
                return i + 1L;
            }
        }
    }

    /** Nombre d'essais pour trouver un condensé commençant par k zéros hexadécimaux. */
    public static long essaisPrefixe(int k) {
        String cible = "0".repeat(k);
        for (long i = 0; ; i++) {
            if (CryptoUtils.sha256Hex("preimage-" + i).startsWith(cible)) {
                return i + 1;
            }
        }
    }

    private static long prefixeEnBits(byte[] hash, int bits) {
        long valeur = 0;
        for (int i = 0; i < 8; i++) {
            valeur = (valeur << 8) | (hash[i] & 0xFF);
        }
        return valeur >>> (64 - bits);
    }
}
