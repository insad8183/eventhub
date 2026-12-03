package com.eventhub.user.service.mapper;

import com.eventhub.user.domain.User;
import com.eventhub.user.service.dto.UserResponseDto;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

/**
 * Conversion entité -> DTO de réponse. On n'écrit que l'interface : MapStruct génère l'implémentation
 * (classe UserMapperImpl dans target/generated-sources/annotations) à la compilation.
 * <p>
 * componentModel = "spring" : l'implémentation est un bean Spring, injectable dans un service.
 * unmappedTargetPolicy = ERROR : si on ajoute un champ à UserResponseDto sans dire comment le remplir,
 * la compilation échoue au lieu de laisser le champ vide en silence.
 * <p>
 * Pas de méthode DTO -> entité : la création passe par User.register(...), qui garantit
 * qu'un User est toujours complet. MapStruct ne pourrait d'ailleurs pas appeler le
 * constructeur protégé de User depuis ce package.
 */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface UserMapper {

    /** Les champs de même nom sont copiés automatiquement via les getters de User. */
    UserResponseDto toResponse(User user);
}
