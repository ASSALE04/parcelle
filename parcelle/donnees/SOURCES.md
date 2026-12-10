# Sources des données

| Donnée | Producteur | Jeu de données | Licence | Utilisation dans Parcelle |
|---|---|---|---|---|
| Aires des AOC viticoles | INAO | [Délimitation parcellaire des AOC viticoles](https://www.data.gouv.fr/datasets/5aaf6b7ec751df67b0d7a87f), fichier du 30/11/2026 | Licence Ouverte Etalab 2.0 | appellations, régions, sous-régions (contours) |
| Parcelles et lieux-dits | DGFiP / Etalab | [Cadastre Etalab](https://cadastre.data.gouv.fr/datasets/cadastre-etalab), millésime « latest » | Licence Ouverte Etalab 2.0 | parcelles et terroirs de 7 communes de la Côte de Nuits et de Pauillac |
| Régions, départements | Etalab (d'après IGN Admin Express) | [Contours administratifs 2025](https://etalab-datasets.geo.data.gouv.fr/contours-administratifs/2025/) | Licence Ouverte Etalab 2.0 | réserve (fond de carte) |

**Mention à afficher dans le site** : « Sources : INAO, DGFiP — cadastre Etalab, Licence Ouverte 2.0 ».

## Limites connues

- Le fichier INAO est **informatif** : seule la délimitation officielle (cahiers des charges, plans déposés en mairie) fait foi.
- Le fichier INAO **ne contient pas la Champagne** : la région n'apparaît donc pas sur la carte.
- Les types d'appellation (régionale, communale, grand cru…) ne figurent pas dans le fichier INAO :
  ils sont déduits (nombre de communes, mention « premier cru » / « grand cru », liste des grands crus de Bourgogne),
  voir `transformer.sql`.
- Les **domaines, cuvées, compositions et prix sont fictifs** (`generer_commerce.sql`, graine fixe) :
  aucun nom de domaine réel, aucun prix réel.
- **Contours affichés généralisés** (`generaliser.sql`) : pour la carte, les aires sont redessinées sur une grille
  (2 km pour une région, 100 m pour une appellation), ce qui gomme les très petits îlots. Les calculs
  (rattachement des parcelles, recherche) utilisent toujours le tracé INAO exact.
- **Fond de carte** : régions administratives Etalab, simplifiées à environ 1 km, purement décoratives.

## Rejouer l'import

```powershell
.\donnees\importer.ps1
```
