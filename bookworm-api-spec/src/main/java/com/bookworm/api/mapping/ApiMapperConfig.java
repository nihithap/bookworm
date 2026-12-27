package com.bookworm.api.mapping;

import org.mapstruct.InjectionStrategy;
import org.mapstruct.MapperConfig;
import org.mapstruct.MappingConstants;
import org.mapstruct.NullValueCheckStrategy;
import org.mapstruct.NullValueMappingStrategy;
import org.mapstruct.NullValuePropertyMappingStrategy;
import org.mapstruct.ReportingPolicy;

/**
 * Shared MapStruct configuration for every web-edge mapper ({@code @Mapper(config = ApiMapperConfig.class)}).
 *
 * <ul>
 *   <li>{@code unmappedTargetPolicy = ERROR}: a DTO component that nobody maps fails the build. Components that are
 *       deliberately filled by an application service are listed with {@code @Mapping(ignore = true)}.</li>
 *   <li>{@code nullValueCheckStrategy = ALWAYS}: a null source property never reaches a setter or constructor
 *       argument through a conversion that would dereference it.</li>
 *   <li>{@code nullValueMappingStrategy = RETURN_NULL}: a null bean maps to {@code null}, never to an empty DTO.</li>
 *   <li>Iterables and maps: a null source maps to an empty collection.</li>
 *   <li>{@code nullValuePropertyMappingStrategy = IGNORE}: used by {@code @MappingTarget} updates, so a null
 *       request property leaves the entity value unchanged (PATCH semantics). Full-replace (PUT) update methods
 *       override this with {@code SET_TO_NULL}.</li>
 * </ul>
 */
@MapperConfig(
        componentModel = MappingConstants.ComponentModel.SPRING,
        injectionStrategy = InjectionStrategy.CONSTRUCTOR,
        unmappedTargetPolicy = ReportingPolicy.ERROR,
        unmappedSourcePolicy = ReportingPolicy.IGNORE,
        nullValueCheckStrategy = NullValueCheckStrategy.ALWAYS,
        nullValueMappingStrategy = NullValueMappingStrategy.RETURN_NULL,
        nullValueIterableMappingStrategy = NullValueMappingStrategy.RETURN_DEFAULT,
        nullValueMapMappingStrategy = NullValueMappingStrategy.RETURN_DEFAULT,
        nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE,
        uses = CommonMappings.class)
public interface ApiMapperConfig {
}
