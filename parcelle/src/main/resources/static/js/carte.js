import * as maplibregl from "/webjars/maplibre-gl/dist/maplibre-gl.mjs";

// Carte de navigation : MapLibre affiche les zones (et, au niveau le plus fin, les parcelles) ;
// HTMX gère le panneau. La carte ne décide rien : elle lit dans le panneau quelles couches
// afficher (data-carte, data-parcelles, data-selection). Un clic sur une zone revient à cliquer
// le lien correspondant du panneau ; un clic sur une parcelle ouvre sa fiche.
{
    const COULEURS = {
        fond: '#08110e',
        terre: '#10201a',
        frontiere: '#24392f',
        menthe: '#1fe08f',
        or: '#e0b15c',
        blanc: '#ffffff',
        lavande: '#8191e6'
    };
    // Une teinte par zone, dans l'ordre des zones : la même pastille apparaît dans la liste du panneau.
    // Teintes de terroir (vert, rose lie-de-vin, ocre, bleu, bordeaux…), lisibles sur fond sombre.
    const TEINTES = ['#3f9b5f', '#c4527a', '#d9a441', '#3a7bd5', '#a33a4f', '#5fb88a', '#c97b3d', '#8191e6'];
    const VIDE = { type: 'FeatureCollection', features: [] };
    const PETIT_ECRAN = window.matchMedia('(max-width: 900px)');
    const SANS_ANIMATION = window.matchMedia('(prefers-reduced-motion: reduce)');

    // Vue aérienne IGN (Géoplateforme, Licence Ouverte) : n'apparaît qu'au niveau des parcelles
    const ORTHO_IGN = 'https://data.geopf.fr/wmts?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0'
        + '&LAYER=ORTHOIMAGERY.ORTHOPHOTOS&STYLE=normal&TILEMATRIXSET=PM&FORMAT=image/jpeg'
        + '&TILEMATRIX={z}&TILEROW={y}&TILECOL={x}';

    const carte = new maplibregl.Map({
        container: 'carte',
        style: {
            version: 8,
            sources: {},
            layers: [{ id: 'fond', type: 'background', paint: { 'background-color': COULEURS.fond } }]
        },
        bounds: [[-5, 41.3], [9.6, 51.1]],
        fitBoundsOptions: { padding: marges() },
        attributionControl: false,
        dragRotate: false,
        pitchWithRotate: false
    });
    carte.touchZoomRotate.disableRotation();
    carte.addControl(new maplibregl.NavigationControl({ showCompass: false }), 'top-left');
    carte.addControl(new maplibregl.AttributionControl({
        compact: true,
        customAttribution: 'Aires INAO · cadastre Etalab'
    }), 'bottom-left');

    const infobulle = document.getElementById('infobulle');
    const legende = document.getElementById('legende-parcelles');
    const survol = { zones: null, parcelles: null, reperes: null };
    const affiche = { zones: null, parcelles: null, reperes: null };
    const collections = { zones: VIDE, parcelles: VIDE, reperes: VIDE };
    let selection = null;

    /** Marges laissées libres par le panneau (à droite sur grand écran, en bas sur mobile). */
    // Marges du cadrage : la carte se cale dans la partie que le panneau ne couvre pas.
    // Bornées pour qu'il reste toujours de la carte visible : sinon, dans une fenêtre étroite,
    // MapLibre refuse le cadrage (« Map cannot fit within canvas ») et la carte reste vide.
    function marges() {
        const VISIBLE_MIN = 160;   // ici et non au niveau du module : marges() sert dès la création de la carte
        const cadre = document.querySelector('.cadre-panneau');
        const conteneur = document.getElementById('carte');
        const largeur = conteneur ? conteneur.clientWidth : window.innerWidth;
        const hauteur = conteneur ? conteneur.clientHeight : window.innerHeight;
        const m = PETIT_ECRAN.matches
            ? { top: 32, left: 24, right: 24, bottom: (cadre ? cadre.offsetHeight : 0) + 24 }
            : { top: 40, left: 72, bottom: 40, right: (cadre ? cadre.offsetWidth : 440) + 56 };
        m.right = Math.max(0, Math.min(m.right, largeur - m.left - VISIBLE_MIN));
        m.bottom = Math.max(0, Math.min(m.bottom, hauteur - m.top - VISIBLE_MIN));
        if (largeur - m.left - m.right < VISIBLE_MIN) m.left = 0;
        if (hauteur - m.top - m.bottom < VISIBLE_MIN) m.top = 0;
        return m;
    }

    function marquer(source, id, etat = 'survol') {
        const precedent = etat === 'survol' ? survol[source] : selection;
        if (precedent !== null) carte.setFeatureState({ source, id: precedent }, { [etat]: false });
        if (etat === 'survol') survol[source] = id; else selection = id;
        if (id !== null) carte.setFeatureState({ source, id }, { [etat]: true });
        // la liste du panneau suit le survol de la carte
        if (source === 'zones' && etat === 'survol') {
            document.querySelectorAll('#panneau a.survol').forEach(a => a.classList.remove('survol'));
            if (id !== null) lienVers(id)?.classList.add('survol');
        }
    }

    function teinte(rang) {
        return TEINTES[(rang - 1) % TEINTES.length];
    }

    /** La pastille de chaque zone dans le panneau prend la teinte de la zone sur la carte. */
    function teinterLaListe(collection) {
        for (const f of collection.features) {
            lienVers(f.id)?.style.setProperty('--teinte', teinte(f.properties.rang));
        }
    }

    /**
     * Charge une couche si son adresse a changé. Seul le fragment (#…) a changé : mêmes objets,
     * nouvel état (une parcelle vient d'être ajoutée) ; on recharge alors sans recadrer la vue.
     */
    async function charger(source, url) {
        if ((url || '') === (affiche[source] || '')) return false;
        const memeCouche = Boolean(url) && url.split('#')[0] === (affiche[source] || '').split('#')[0];
        affiche[source] = url || null;
        const collection = url ? await (await fetch(url)).json() : VIDE;
        collections[source] = collection;
        survol[source] = null;
        if (source === 'parcelles') selection = null;
        carte.removeFeatureState({ source });   // un état « survolé » survivrait sinon au changement de couche
        carte.getSource(source).setData(collection);
        if (collection.bbox && !memeCouche) {
            const [x1, y1, x2, y2] = collection.bbox;
            carte.fitBounds([[x1, y1], [x2, y2]], {
                padding: marges(), maxZoom: 16, duration: SANS_ANIMATION.matches ? 0 : 800
            });
        }
        return true;
    }

    /**
     * Trois façons de montrer les zones :
     * - navigation : chaque zone dans sa teinte ;
     * - parcelles : vue aérienne, zones en simple contour, légende visible ;
     * - recherche : les zones du périmètre en menthe, les autres estompées.
     */
    function appliquerMode(parcelles, recherche) {
        // placer un domaine demande aussi la vue aérienne (elle n'apparaît qu'en zoomant)
        const aerienne = parcelles || mode() === 'admin-position';
        carte.setLayoutProperty('ortho', 'visibility', aerienne ? 'visible' : 'none');
        carte.setPaintProperty('zones-remplissage', 'fill-opacity',
            parcelles ? 0.04
                : recherche ? ['case', survole(), 0.85, auPerimetre(), 0.75, 0.22]
                    : ['case', survole(), 0.9, 0.72]);
        carte.setPaintProperty('zones-contour', 'line-color', parcelles ? COULEURS.menthe : COULEURS.fond);
        carte.setPaintProperty('zones-contour', 'line-width', parcelles ? 1.5 : 0.8);
        legende.hidden = !parcelles;
    }

    /** Mode recherche : quelles zones affichées font partie du périmètre ? */
    function perimetre() {
        const panneau = document.getElementById('panneau');
        return {
            actif: panneau?.dataset.mode === 'recherche',
            // accords : les régions des vins conseillés sont allumées, sans clic pour les modifier
            surligne: ['recherche', 'accords'].includes(panneau?.dataset.mode),
            // une sous-partie remplacée seule (liste des vins conseillés) porte ses propres zones
            zones: ((panneau?.querySelector('[data-zones]') || panneau)?.dataset.zones || '').split(',').filter(Boolean).map(Number),
            vueIncluse: panneau?.dataset.vueIncluse === 'true'
        };
    }

    function marquerPerimetre() {
        const p = perimetre();
        for (const f of collections.zones.features) {
            carte.setFeatureState({ source: 'zones', id: f.id },
                { perimetre: p.surligne && (p.vueIncluse || p.zones.includes(f.id)) });
        }
    }

    async function synchroniser() {
        const panneau = document.getElementById('panneau');
        if (!panneau || !carte.getSource('zones')) return;
        await charger('zones', panneau.dataset.carte);
        teinterLaListe(collections.zones);   // le panneau vient peut-être d'être remplacé
        marquerPerimetre();
        await charger('parcelles', panneau.dataset.parcelles);
        appliquerMode(Boolean(panneau.dataset.parcelles), perimetre().surligne);
        marquer('parcelles', panneau.dataset.selection ? Number(panneau.dataset.selection) : null, 'selection');
        marquerRaccourcisDePrix();
        await afficherReperes(panneau);
    }

    // ------------------------------------------------------------------ administration

    function mode() {
        return document.getElementById('panneau')?.dataset.mode || 'navigation';
    }

    /** Repères des domaines : tous (tableau de bord) ou celui de la fiche ouverte. */
    async function afficherReperes(panneau) {
        if (panneau.dataset.reperes) {
            await charger('reperes', panneau.dataset.reperes);
            return;
        }
        const repere = panneau.dataset.repere || '';
        if (affiche.reperes === `repere:${repere}`) return;
        affiche.reperes = `repere:${repere}`;
        placerRepere(repere ? repere.split(',').map(Number) : null, true);
    }

    function placerRepere(position, centrer) {
        carte.getSource('reperes').setData(!position ? VIDE : {
            type: 'FeatureCollection',
            features: [{ type: 'Feature', id: 0, properties: {}, geometry: { type: 'Point', coordinates: position } }]
        });
        if (position && centrer) {
            carte.flyTo({ center: position, zoom: Math.max(carte.getZoom(), 14),
                          padding: marges(), duration: SANS_ANIMATION.matches ? 0 : 900 });
        }
    }

    /** Clic sur la carte en mode « placer le domaine » : la position va dans le formulaire. */
    function placerLeDomaine(lngLat) {
        const formulaire = document.getElementById('longitude')?.form;
        if (!formulaire) return;
        formulaire.elements.longitude.value = lngLat.lng.toFixed(6);
        formulaire.elements.latitude.value = lngLat.lat.toFixed(6);
        placerRepere([lngLat.lng, lngLat.lat], false);
    }

    // saisie des coordonnées au clavier : le repère suit
    document.addEventListener('input', (e) => {
        if (e.target.id !== 'longitude' && e.target.id !== 'latitude') return;
        const f = e.target.form;
        const lng = parseFloat(f.elements.longitude.value);
        const lat = parseFloat(f.elements.latitude.value);
        placerRepere(Number.isFinite(lng) && Number.isFinite(lat) ? [lng, lat] : null, false);
    });
    document.addEventListener('click', (e) => {
        if (!e.target.closest('[data-effacer-position]')) return;
        const f = e.target.closest('form');
        f.elements.longitude.value = '';
        f.elements.latitude.value = '';
        placerRepere(null, false);
    });

    /** Clic sur une parcelle en mode « parcelles d'un domaine » : ajout ou retrait, le panneau revient à jour. */
    function basculerParcelle(id) {
        const adresse = document.getElementById('panneau').dataset.basculer.replace('{parcelle}', id);
        htmx.ajax('POST', adresse, { target: '#panneau', swap: 'outerHTML' });
    }

    function infobulleParcelle(p) {
        const ref = p.reference ? `Parcelle ${p.reference}` : 'Parcelle';
        if (mode() !== 'admin-parcelles') {
            return p.exploitee ? `${ref} exploitée · voir la fiche` : `${ref} · voir la fiche`;
        }
        const domaine = document.getElementById('panneau').dataset.domaine;
        const autres = p.autres > 0 ? ` (aussi exploitée par ${p.autres} autre${p.autres > 1 ? 's' : ''} domaine${p.autres > 1 ? 's' : ''})` : '';
        return (p.exploitee ? `Retirer ${ref} de ${domaine}` : `Ajouter ${ref} à ${domaine}`) + autres;
    }

    const survole = () => ['boolean', ['feature-state', 'survol'], false];
    const choisie = () => ['boolean', ['feature-state', 'selection'], false];
    const auPerimetre = () => ['boolean', ['feature-state', 'perimetre'], false];

    carte.on('load', () => {
        // Fond : régions administratives, sombres, sous les vignobles
        carte.addSource('fond', { type: 'geojson', data: '/api/zones/fond.geojson' });
        carte.addLayer({ id: 'fond-remplissage', type: 'fill', source: 'fond',
                         paint: { 'fill-color': COULEURS.terre } });
        carte.addLayer({ id: 'fond-contour', type: 'line', source: 'fond',
                         paint: { 'line-color': COULEURS.frontiere, 'line-width': 0.8 } });

        carte.addSource('ortho', {
            type: 'raster', tiles: [ORTHO_IGN], tileSize: 256, maxzoom: 19,
            attribution: '© IGN – Géoplateforme'
        });
        carte.addLayer({
            id: 'ortho', type: 'raster', source: 'ortho', minzoom: 11,
            layout: { visibility: 'none' },
            // légèrement assombrie : les contours restent lisibles et la page garde son ambiance
            paint: { 'raster-brightness-max': 0.78, 'raster-saturation': -0.15 }
        });

        carte.addSource('zones', { type: 'geojson', data: VIDE });
        carte.addSource('parcelles', { type: 'geojson', data: VIDE });

        carte.addLayer({
            id: 'zones-remplissage', type: 'fill', source: 'zones',
            paint: {
                'fill-color': ['case', survole(), COULEURS.menthe, auPerimetre(), COULEURS.menthe,
                               ['to-color', ['at', ['%', ['-', ['get', 'rang'], 1], TEINTES.length], ['literal', TEINTES]]]],
                'fill-opacity': ['case', survole(), 0.9, 0.72]
            }
        });
        carte.addLayer({
            id: 'zones-contour', type: 'line', source: 'zones',
            paint: { 'line-color': COULEURS.fond, 'line-width': 0.8 }
        });

        // Parcelles exploitées par un autre domaine (administration uniquement)
        const autreDomaine = ['>', ['coalesce', ['get', 'autres'], 0], 0];

        // Parcelles : l'état se lit aussi à l'épaisseur du contour, pas seulement à la couleur
        carte.addLayer({
            id: 'parcelles-remplissage', type: 'fill', source: 'parcelles',
            paint: {
                'fill-color': ['case', choisie(), COULEURS.or,
                               survole(), COULEURS.blanc,
                               ['get', 'exploitee'], COULEURS.menthe, autreDomaine, COULEURS.lavande, COULEURS.fond],
                'fill-opacity': ['case', choisie(), 0.5, survole(), 0.25,
                                 ['get', 'exploitee'], 0.32, autreDomaine, 0.22, 0.08]
            }
        });
        carte.addLayer({
            id: 'parcelles-contour', type: 'line', source: 'parcelles',
            paint: {
                'line-color': ['case', choisie(), COULEURS.or,
                               ['get', 'exploitee'], COULEURS.menthe, autreDomaine, COULEURS.lavande,
                               'rgba(255,255,255,0.75)'],
                'line-width': ['case', choisie(), 3.5, survole(), 2.5, ['get', 'exploitee'], 1.6, 0.7]
            }
        });

        // Domaines (administration) : un point doré cerné de sombre, lisible sur la vue aérienne
        carte.addSource('reperes', { type: 'geojson', data: VIDE });
        carte.addLayer({
            id: 'reperes-point', type: 'circle', source: 'reperes',
            paint: {
                'circle-radius': ['case', survole(), 9, 7],
                'circle-color': COULEURS.or,
                'circle-stroke-color': COULEURS.fond,
                'circle-stroke-width': 2.5
            }
        });
        synchroniser();
    });

    function montrerInfobulle(e, texte) {
        infobulle.textContent = texte;
        infobulle.style.left = `${e.point.x + 14}px`;
        infobulle.style.top = `${e.point.y + 14}px`;
        infobulle.hidden = false;
    }

    function parcelleSous(point) {
        return carte.queryRenderedFeatures(point, { layers: ['parcelles-remplissage'] })[0];
    }

    carte.on('mousemove', (e) => {
        const m = mode();
        if (m === 'admin-domaines') {
            // plusieurs domaines peuvent partager un point (centre de leur commune) : on les nomme tous
            const sous = carte.queryRenderedFeatures(e.point, { layers: ['reperes-point'] });
            marquer('reperes', sous.length ? sous[0].id : null);
            carte.getCanvas().style.cursor = sous.length ? 'pointer' : '';
            if (sous.length) montrerInfobulle(e, sous.map(f => f.properties.nom).join(' · '));
            else infobulle.hidden = true;
            return;
        }
        if (m === 'admin-position') {
            carte.getCanvas().style.cursor = 'crosshair';
            montrerInfobulle(e, 'Placer le domaine ici');
            return;
        }
        if (m === 'admin-cuvee') {
            carte.getCanvas().style.cursor = '';
            infobulle.hidden = true;
            return;
        }
        const parcelle = parcelleSous(e.point);
        if (parcelle) {
            marquer('zones', null);
            marquer('parcelles', parcelle.id);
            carte.getCanvas().style.cursor = 'pointer';
            montrerInfobulle(e, infobulleParcelle(parcelle.properties));
            return;
        }
        marquer('parcelles', null);
        const zone = carte.queryRenderedFeatures(e.point, { layers: ['zones-remplissage'] })[0];
        const p = perimetre();
        if (zone && (p.actif || lienVers(zone.id))) {
            marquer('zones', zone.id);
            carte.getCanvas().style.cursor = 'pointer';
            const nom = zone.properties.libelle;
            // en recherche, l'infobulle annonce l'effet du clic
            montrerInfobulle(e, !p.actif ? nom
                : p.zones.includes(zone.id) ? `Retirer ${nom} du périmètre`
                    : p.vueIncluse ? `Restreindre la recherche à ${nom}`
                        : `Ajouter ${nom} au périmètre`);
        } else {
            marquer('zones', null);
            carte.getCanvas().style.cursor = '';
            infobulle.hidden = true;
        }
    });

    carte.getCanvas().addEventListener('mouseleave', () => {
        marquer('zones', null);
        marquer('parcelles', null);
        marquer('reperes', null);
        infobulle.hidden = true;
    });

    carte.on('click', (e) => {
        const m = mode();
        if (m === 'admin-domaines') {
            const domaine = carte.queryRenderedFeatures(e.point, { layers: ['reperes-point'] })[0];
            if (domaine) {
                const url = `/admin/domaines/${domaine.id}`;
                htmx.ajax('GET', url, { target: '#panneau', swap: 'outerHTML' })
                    .then(() => history.pushState({}, '', url));
            }
            return;
        }
        if (m === 'admin-position') {
            placerLeDomaine(e.lngLat);
            return;
        }
        if (m === 'admin-cuvee') return;
        const parcelle = parcelleSous(e.point);
        if (parcelle && m === 'admin-parcelles') {
            infobulle.hidden = true;   // elle annonçait l'action qu'on vient de faire
            basculerParcelle(parcelle.id);
            return;
        }
        if (parcelle) {
            const url = `/parcelles/${parcelle.id}`;
            htmx.ajax('GET', url, { target: '#panneau', swap: 'outerHTML' })
                .then(() => history.pushState({}, '', url));
            return;
        }
        const zone = carte.queryRenderedFeatures(e.point, { layers: ['zones-remplissage'] })[0];
        if (zone && perimetre().actif) {
            // Recherche : le clic ajoute la zone au périmètre ou l'en retire (règles dans Perimetre.java).
            // Le serveur renvoie l'adresse canonique (en-tête HX-Push-Url).
            const url = new URL(location.href);
            url.searchParams.delete('nombre');
            url.searchParams.set('basculer', zone.id);
            htmx.ajax('GET', url.pathname + url.search, { target: '#panneau', swap: 'outerHTML' });
            return;
        }
        const lien = zone && lienVers(zone.id);
        if (lien) lien.click();
    });

    // Raccourcis de prix (« 30 – 100 € ») : ils remplissent les deux champs, puis relancent la recherche
    document.addEventListener('click', (e) => {
        const bouton = e.target.closest('button[data-prix-min]');
        if (!bouton) return;
        const formulaire = bouton.form;
        const dejaActif = bouton.getAttribute('aria-pressed') === 'true';
        formulaire.elements.prixMin.value = dejaActif ? '' : bouton.dataset.prixMin;
        formulaire.elements.prixMax.value = dejaActif ? '' : bouton.dataset.prixMax;
        formulaire.dispatchEvent(new Event('change', { bubbles: true }));
        marquerRaccourcisDePrix();
    });

    function marquerRaccourcisDePrix() {
        const formulaire = document.getElementById('formulaire-recherche');
        if (!formulaire) return;
        for (const b of formulaire.querySelectorAll('button[data-prix-min]')) {
            const actif = b.dataset.prixMin === formulaire.elements.prixMin.value
                && b.dataset.prixMax === formulaire.elements.prixMax.value;
            b.setAttribute('aria-pressed', String(actif));
        }
    }
    document.addEventListener('input', (e) => {
        if (e.target.name === 'prixMin' || e.target.name === 'prixMax') marquerRaccourcisDePrix();
    });

    function lienVers(id) {
        return document.querySelector(`#panneau a[data-zone-id="${id}"]`);
    }

    // Survoler (ou parcourir au clavier) une zone de la liste la met en évidence sur la carte
    for (const [entree, sortie] of [['mouseover', 'mouseout'], ['focusin', 'focusout']]) {
        document.addEventListener(entree, (e) => {
            const lien = e.target.closest('#panneau a[data-zone-id]');
            if (lien && carte.getSource('zones')) marquer('zones', Number(lien.dataset.zoneId));
        });
        document.addEventListener(sortie, (e) => {
            if (e.target.closest('#panneau a[data-zone-id]')) marquer('zones', null);
        });
    }

    // Après chaque changement de panneau (clic, retour arrière du navigateur), la carte suit
    document.addEventListener('htmx:afterSettle', synchroniser);
    document.addEventListener('htmx:historyRestore', synchroniser);

    // Entrées d'historique créées par un clic sur une parcelle (pushState hors HTMX) :
    // HTMX ne sait pas les restaurer, on recharge donc la page demandée depuis le serveur.
    window.addEventListener('popstate', (e) => {
        if (!e.state || !e.state.htmx) location.reload();
    });
}

// Recherche : on n'envoie que les critères remplis, pour des adresses courtes et lisibles
// (« /recherche?prixMin=100&prixMax=300&zone=21 » plutôt qu'une suite de champs vides).
document.addEventListener('htmx:configRequest', (e) => {
    if (e.detail.elt.id !== 'formulaire-recherche') return;
    const p = e.detail.parameters;
    for (const cle of [...p.keys()]) {
        if (p.getAll(cle).every(v => v === '')) p.delete(cle);
    }
    if (p.get('tri') === 'PRIX_CROISSANT') p.delete('tri');   // tri par défaut
});

// Administration : chaque requête HTMX qui modifie (POST) porte le jeton CSRF de la page
document.addEventListener('htmx:configRequest', (e) => {
    const jeton = document.querySelector('meta[name="csrf-jeton"]');
    if (!jeton || e.detail.verb === 'get') return;
    e.detail.headers[document.querySelector('meta[name="csrf-entete"]').content] = jeton.content;
});

// Accords : filtre instantané de la liste des plats, sans accents ni majuscules
document.addEventListener('input', (e) => {
    if (!e.target.matches('[data-filtre-plats]')) return;
    const normaliser = (s) => s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();
    const cherche = normaliser(e.target.value.trim());
    let visibles = 0;
    for (const section of document.querySelectorAll('#liste-plats .categorie-plats')) {
        let dansSection = 0;
        for (const li of section.querySelectorAll('li')) {
            const ok = normaliser(li.textContent).includes(cherche);
            li.hidden = !ok;
            if (ok) dansSection++;
        }
        section.hidden = dansSection === 0;
        visibles += dansSection;
    }
    document.querySelector('[data-aucun-plat]').hidden = visibles > 0;
});
