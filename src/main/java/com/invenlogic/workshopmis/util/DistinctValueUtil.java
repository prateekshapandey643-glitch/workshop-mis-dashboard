package com.invenlogic.workshopmis.util;

import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;

import java.util.List;

// Powers the Report Builder's per-field "Pick a value" dropdown in the
// Custom AutoFilter block: one generic "SELECT DISTINCT <field> FROM
// <entity> WHERE <field> IS NOT NULL AND <field> <> '' ORDER BY <field>"
// built with the Criteria API, instead of writing a separate @Query for
// every (entity, field) combination the frontend might ask about. Callers
// MUST validate `field` against a fixed whitelist of real attribute names
// before calling this - it is never safe to pass an unvalidated, user-typed
// field name straight into root.get(...).
public class DistinctValueUtil {

    public static List<String> distinctStrings(EntityManager em, Class<?> entityClass, String field) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<String> cq = cb.createQuery(String.class);
        Root<?> root = cq.from(entityClass);
        Path<String> path = root.get(field);
        cq.select(path).distinct(true)
          .where(cb.and(cb.isNotNull(path), cb.notEqual(path, "")))
          .orderBy(cb.asc(path));
        return em.createQuery(cq).getResultList();
    }
}
