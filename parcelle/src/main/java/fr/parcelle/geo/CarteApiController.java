package fr.parcelle.geo;

import java.time.Duration;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import fr.parcelle.parcelle.ParcelleDao;

/**
 * API GeoJSON consommée par la carte (MapLibre).
 */
@RestController
@RequestMapping("/api/zones")
public class CarteApiController {

    private static final MediaType GEO_JSON = MediaType.parseMediaType("application/geo+json");

    private final ZoneDao zones;
    private final ParcelleDao parcelles;
    private final FondCarteDao fond;

    public CarteApiController(ZoneDao zones, ParcelleDao parcelles, FondCarteDao fond) {
        this.fond = fond;
        this.zones = zones;
        this.parcelles = parcelles;
    }

    @GetMapping("/fond.geojson")
    public ResponseEntity<String> fond() {
        return reponse(fond.geoJson());
    }

    @GetMapping("/racines.geojson")
    public ResponseEntity<String> racines() {
        return reponse(zones.geoJsonRacines());
    }

    @GetMapping("/{id}/carte.geojson")
    public ResponseEntity<String> carte(@PathVariable long id) {
        return reponse(zones.geoJsonCarte(id));
    }

    /** Parcelles cadastrales d'une zone (appellation ou lieu-dit des communes détaillées). */
    @GetMapping("/{id}/parcelles.geojson")
    public ResponseEntity<String> parcelles(@PathVariable long id) {
        return zones.trouver(id)
                .map(z -> z.terroirId() != null ? parcelles.geoJsonDuTerroir(z.terroirId())
                        : z.appellationId() != null ? parcelles.geoJsonDeLAppellation(z.appellationId())
                        : "{\"type\":\"FeatureCollection\",\"features\":[]}")
                .map(CarteApiController::reponse)
                .orElse(ResponseEntity.notFound().build());
    }

    private static ResponseEntity<String> reponse(String geoJson) {
        return ResponseEntity.ok()
                .contentType(GEO_JSON)
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)))
                .body(geoJson);
    }
}
