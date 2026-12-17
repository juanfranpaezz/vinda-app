package com.vinda.vinda.utils;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Utilidad para paginar listas en memoria.
 *
 * Centraliza el patrón de paginación manual que aparecía repetido en múltiples
 * métodos de AppointmentServiceImpl y otros servicios.
 *
 * NOTA: La paginación en BD (via Pageable en el repositorio) siempre es preferible.
 * Esta clase es el fallback para los casos donde la query ya devuelve una List
 * por razones de filtrado post-carga que no se pueden hacer en SQL.
 */
public final class PageUtils {

    private PageUtils() {}

    /**
     * Pagina una lista en memoria aplicando el offset y pageSize del Pageable.
     *
     * @param list     lista completa a paginar
     * @param pageable parámetros de paginación
     * @param <T>      tipo de elemento
     * @return Page con el subset correspondiente
     */
    public static <T> Page<T> paginate(List<T> list, Pageable pageable) {
        int total = list.size();
        int start = (int) pageable.getOffset();
        int end = Math.min(start + pageable.getPageSize(), total);
        List<T> pageContent = start < total ? list.subList(start, end) : List.of();
        return new PageImpl<>(pageContent, pageable, total);
    }

    /**
     * Pagina una lista en memoria y aplica un mapper a cada elemento del slice resultante.
     * Evita mapear toda la lista cuando solo se necesita la página solicitada.
     *
     * @param list     lista completa a paginar (sin mapear)
     * @param pageable parámetros de paginación
     * @param mapper   función de transformación aplicada al slice
     * @param <S>      tipo de origen
     * @param <T>      tipo de destino
     * @return Page del tipo destino
     */
    public static <S, T> Page<T> paginateAndMap(List<S> list, Pageable pageable, Function<S, T> mapper) {
        int total = list.size();
        int start = (int) pageable.getOffset();
        int end = Math.min(start + pageable.getPageSize(), total);
        List<T> pageContent = start < total
                ? list.subList(start, end).stream().map(mapper).collect(Collectors.toList())
                : List.of();
        return new PageImpl<>(pageContent, pageable, total);
    }
}
