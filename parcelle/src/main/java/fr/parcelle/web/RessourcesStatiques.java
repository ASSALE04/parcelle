package fr.parcelle.web;

import java.time.Duration;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.LiteWebJarsResourceResolver;
import org.springframework.web.servlet.resource.VersionResourceResolver;

/**
 * Fichiers statiques servis sur leurs seuls chemins (/css, /js, /img, /webjars).
 *
 * Pourquoi pas la configuration par défaut de Spring Boot ? Elle sert les fichiers statiques sur « /** ».
 * Chaque lien de page (@{/cuvees/104}…) passait alors par la chaîne de ressources, qui vérifiait
 * sur le disque, dans quatre dossiers, qu'aucun fichier ne portait ce nom : environ 10 ms par lien,
 * plus d'une seconde pour la liste des vins de Bourgogne. (spring.web.resources.add-mappings: false)
 */
@Configuration
public class RessourcesStatiques implements WebMvcConfigurer {

    private static final CacheControl UN_AN = CacheControl.maxAge(Duration.ofDays(365)).cachePublic();

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registre) {
        // CSS et JS : l'empreinte du contenu est dans l'URL (parcelle-3f2a….css) → cache d'un an sans risque
        registre.addResourceHandler("/css/**", "/js/**")
                .addResourceLocations("classpath:/static/css/", "classpath:/static/js/")
                .setCacheControl(UN_AN)
                .resourceChain(true)
                .addResolver(new VersionResourceResolver().addContentVersionStrategy("/**"));

        registre.addResourceHandler("/img/**")
                .addResourceLocations("classpath:/static/img/")
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(7)));

        // HTMX et MapLibre, sans numéro de version dans l'URL (webjars-locator-lite)
        registre.addResourceHandler("/webjars/**")
                .addResourceLocations("classpath:/META-INF/resources/webjars/")
                .setCacheControl(UN_AN)
                .resourceChain(true)
                .addResolver(new LiteWebJarsResourceResolver());
    }
}
