package fr.parcelle.accords;

/** Un style de vin (couleur et région), décrit par ses cépages principaux. */
public record Style(long id, String libelle, String cepages, ProfilVin profil) {
}
