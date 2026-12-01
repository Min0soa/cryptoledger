# CryptoLedger — mini-chaîne de blocs

IFT605 / IFT713 — Systèmes répartis et multi-agents, Automne 2026.
Java 21, Maven 3.9, JUnit 5. Aucune bibliothèque Bitcoin externe.

## Structure

```
cryptoledger-parent/
├── crypto/         Module 1 : SHA-256, engagement, ECDSA, adresses Base58     (Minosoa)
├── transactions/   Module 3 : UTXO, transactions, script P2PKH                 (Minosoa)
├── blockchain/     Module 2 : arbre de Merkle, blocs, chaîne tamper-evident     (Minosoa)
├── consensus/      Module 4 : preuve de travail, difficulté, double dépense     (Zineb, à compléter)
├── network/        Module 5 : portefeuille (Minosoa) + nœuds P2P/gossip         (Zineb, à compléter)
└── demo/           Scénario intégré à 3 nœuds                                   (Zineb, à compléter)
```

Le module `blockchain` dépend de `transactions`, car un bloc contient des transactions.

## Commandes

```bash
mvn test                       # compile tout et lance les tests JUnit 5
mvn -q install -DskipTests     # installe les modules (nécessaire avant exec:java)

# Démonstration des 6 propriétés de SHA-256
mvn -q -pl crypto exec:java -Dexec.mainClass=cryptoledger.crypto.HashPropertiesDemo

# Démonstration des modules 1 à 3 : engagement, trace P2PKH, double dépense,
# tamper-evident et preuve de Merkle
mvn -q -pl blockchain exec:java -Dexec.mainClass=cryptoledger.blockchain.FondationsDemo
```

## Partie de Minosoa (modules 1, 2, 3 et portefeuille)

| Module | Classes | Tests |
|---|---|---|
| 1 — Crypto | `CryptoUtils`, `Base58`, `HashPropertiesDemo` | `CryptoUtilsTest` (12) |
| 2 — Blockchain | `MerkleTree<T>`, `BlockHeader`, `Block`, `Blockchain`, `FondationsDemo` | `MerkleTreeTest` (5), `BlockchainTest` (6) |
| 3 — Transactions | `OutPoint`, `TransactionInput`, `TransactionOutput`, `Transaction`, `UTXOSet`, `Script`, `ScriptInterpreter` | `UTXOSetTest` (10), `ScriptInterpreterTest` (4) |
| 5.2 — Portefeuille | `Wallet`, `TransactionBroadcaster`, `InsufficientFundsException` | `WalletTest` (7) |

### Choix de conception (à reprendre dans le rapport)

- **Courbe P-256 (JCA standard)** plutôt que secp256k1 : permise par l'énoncé, aucune dépendance supplémentaire.
- **Adresse = Base58(SHA-256(pk))**, comme demandé. `OP_HASH160` utilise la même fonction
  (`CryptoUtils.publicKeyHash`) pour que l'adresse et le script restent cohérents.
  Bitcoin utilise RIPEMD-160(SHA-256(pk)) : simplification à mentionner dans l'analyse critique.
- **Identifiant de transaction sans les signatures** : une signature ECDSA est aléatoire ;
  l'inclure changerait l'id après la signature (malléabilité). Même choix que le txid de SegWit.
- **Coinbase** : la hauteur du bloc fait partie de l'id, sinon deux récompenses identiques
  auraient le même id (problème réel corrigé par BIP-34 dans Bitcoin).
- **Arbre de Merkle à paires triées** : `verifyProof(txHash, proof, root)` ne reçoit pas la position
  de la feuille ; les deux enfants sont donc concaténés dans l'ordre croissant avant le hachage.
  Bitcoin concatène gauche puis droite et transmet la position.
- **Feuille de Merkle = SHA-256 de la transaction complète, signatures comprises** :
  toute modification, même d'une signature, change la racine.
- **`BlockHeader.difficulty`** ajouté aux champs demandés (équivalent du champ « bits » de Bitcoin)
  pour que le module 4 puisse vérifier la preuve de travail de chaque bloc.
- **Hachage du bloc = SHA-256(SHA-256(en-tête))** : directement utilisable pour la condition de PoW.
- **`UTXOSet.validate`** donne la raison d'un refus (utile pour les journaux de la démo :
  « double dépense », « signature invalide », etc.).

## Points d'accroche pour Zineb

- **Minage** : `block.getHeader().setNonce(n)`, puis `block.computeHash().startsWith("0".repeat(d))`.
- **Récompense** : `Transaction.coinbase(adresseMineur, 50 * Transaction.SATOSHIS_PER_BTC, hauteur)`.
- **Validation d'un bloc** : appliquer ses transactions sur `utxoSet.copy()` avec `validate`/`addTransaction`.
- **Chaîne concurrente** : `Blockchain.isValidChain(listeDeBlocs)` ; la règle de la chaîne la plus longue reste à ajouter.
- **Portefeuille ↔ nœud** : `wallet.setBroadcaster(tx -> node.broadcastTransaction(tx));`
- **Réseau** : `Transaction`, `Block` et `BlockHeader` sont `Serializable`.
- **Thread-safety** : `UTXOSet`, `Blockchain` et `Wallet` ont des méthodes synchronisées.
