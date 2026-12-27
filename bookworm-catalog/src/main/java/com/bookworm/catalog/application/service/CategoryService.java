package com.bookworm.catalog.application.service;

import com.bookworm.api.model.CategoryRequest;
import com.bookworm.api.model.CategoryResponse;
import com.bookworm.api.model.MoveCategoryRequest;
import com.bookworm.catalog.domain.model.Category;
import com.bookworm.catalog.domain.repository.CategoryRepository;
import com.bookworm.catalog.domain.service.Slugs;
import com.bookworm.catalog.infrastructure.persistence.CatalogStats;
import com.bookworm.catalog.web.mapper.CategoryMapper;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.persistence.Versions;
import com.bookworm.common.security.CallerPrincipal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Category tree (CT1 to CT6). Rules: at most {@value #MAX_DEPTH} levels, no cycles, sibling names and global slugs
 * are unique, and a category with children or books cannot be deleted. The tree is small (hundreds of rows), so
 * each operation loads all categories and works in memory.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class CategoryService {

    public static final int MAX_DEPTH = 3;

    private static final Comparator<Category> ORDER =
            Comparator.comparingInt(Category::getSortOrder).thenComparing(Category::getName);

    private final CategoryRepository categories;
    private final CategoryMapper mapper;
    private final CatalogStats stats;

    /**
     * @param flat      true for the FLAT view (a list, no nesting), false for the TREE view
     * @param parentId  restricts the result to the children (TREE: the subtrees) of this category
     * @param counts    include the number of published books per category
     */
    @Transactional(readOnly = true)
    public List<CategoryResponse> list(boolean flat, UUID parentId, boolean counts) {
        Tree t = tree();
        if (parentId != null && !t.byId.containsKey(parentId)) {
            throw DomainException.notFound("Category");
        }
        Map<UUID, Long> bookCounts = counts ? stats.publishedBooksByCategory(t.byId.keySet()) : null;
        List<Category> roots = t.childrenOf(parentId);
        if (flat) {
            List<CategoryResponse> out = new ArrayList<>();
            flatten(roots, t, bookCounts, out);
            return out;
        }
        return roots.stream().map(c -> node(c, t, bookCounts, true)).toList();
    }

    @Transactional(readOnly = true)
    public CategoryResponse get(UUID id) {
        Tree t = tree();
        Category c = t.require(id);
        return node(c, t, stats.publishedBooksByCategory(List.of(id)), false);
    }

    public CategoryResponse create(CategoryRequest request, CallerPrincipal caller) {
        Tree t = tree();
        Category parent = request.parentId() == null ? null : t.requireParent(request.parentId());
        if (depthOf(parent, t) + 1 > MAX_DEPTH) {
            throw new DomainException(ErrorCode.CATEGORY_MAX_DEPTH_EXCEEDED);
        }
        Category c = mapper.toEntity(request);
        c.setParentCategory(parent);
        c.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
        requireSiblingNameFree(t, c, null);
        c.setSlug(slugFor(c.getSlug(), request.slug() != null, c.getName(), t, null));
        categories.saveAndFlush(c);
        log.info("Category {} created by {}", c.getId(), caller.logId());
        return get(c.getId());
    }

    /** PUT. A different {@code parentId} moves the category, with the same checks as {@link #move}. */
    public CategoryResponse update(UUID id, CategoryRequest request, Long expectedVersion, CallerPrincipal caller) {
        Tree t = tree();
        Category c = t.require(id);
        Versions.check(c, expectedVersion);
        Category parent = request.parentId() == null ? null : t.requireParent(request.parentId());
        UUID oldParent = c.getParentCategory() == null ? null : c.getParentCategory().getId();
        if (!Objects.equals(oldParent, request.parentId())) {
            checkMove(c, parent, t);
        }
        // The slug query runs before the entity is changed, so no half-updated state is flushed.
        String slug = slugFor(request.slug(), request.slug() != null, request.name(), t, id);
        mapper.update(request, c);
        c.setParentCategory(parent);
        c.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
        requireSiblingNameFree(t, c, id);
        c.setSlug(slug);
        categories.saveAndFlush(c);
        log.info("Category {} updated by {}", id, caller.logId());
        return get(id);
    }

    public CategoryResponse move(UUID id, MoveCategoryRequest request, Long expectedVersion, CallerPrincipal caller) {
        Tree t = tree();
        Category c = t.require(id);
        Versions.check(c, expectedVersion);
        Category parent = request.parentId() == null ? null : t.requireParent(request.parentId());
        checkMove(c, parent, t);
        c.setParentCategory(parent);
        if (request.sortOrder() != null) {
            c.setSortOrder(request.sortOrder());
        }
        requireSiblingNameFree(t, c, id);
        categories.saveAndFlush(c);
        log.info("Category {} moved under {} by {}", id, request.parentId(), caller.logId());
        return get(id);
    }

    public void delete(UUID id, Long expectedVersion, CallerPrincipal caller) {
        Tree t = tree();
        Category c = t.require(id);
        Versions.check(c, expectedVersion);
        if (!t.childrenOf(id).isEmpty() || stats.categoryHasBooks(id)) {
            log.warn("Delete of category {} refused: not empty", id);
            throw new DomainException(ErrorCode.CATEGORY_NOT_EMPTY);
        }
        categories.delete(c);
        log.info("Category {} deleted by {}", id, caller.logId());
    }

    // ------------------------------------------------------------------ rules

    private void checkMove(Category c, Category newParent, Tree t) {
        if (newParent != null && (newParent.getId().equals(c.getId()) || t.descendantIds(c.getId()).contains(newParent.getId()))) {
            throw new DomainException(ErrorCode.CATEGORY_CYCLE_DETECTED);
        }
        if (depthOf(newParent, t) + height(c, t) > MAX_DEPTH) {
            throw new DomainException(ErrorCode.CATEGORY_MAX_DEPTH_EXCEEDED);
        }
    }

    /** Levels above and including the category: 0 for "no parent", 1 for a root. */
    private static int depthOf(Category c, Tree t) {
        int d = 0;
        for (Category x = c; x != null; x = x.getParentCategory() == null ? null : t.byId.get(x.getParentCategory().getId())) {
            d++;
        }
        return d;
    }

    /** Levels in the subtree that starts at the category: 1 for a leaf. */
    private static int height(Category c, Tree t) {
        int h = 0;
        for (Category child : t.childrenOf(c.getId())) {
            h = Math.max(h, height(child, t));
        }
        return h + 1;
    }

    private void requireSiblingNameFree(Tree t, Category c, UUID selfId) {
        UUID parentId = c.getParentCategory() == null ? null : c.getParentCategory().getId();
        boolean taken = t.childrenOf(parentId).stream()
                .anyMatch(s -> !s.getId().equals(selfId) && s.getName().equalsIgnoreCase(c.getName()));
        if (taken) {
            throw new DomainException(ErrorCode.CATEGORY_NAME_ALREADY_EXISTS);
        }
    }

    private String slugFor(String current, boolean explicit, String name, Tree t, UUID selfId) {
        String base = current != null ? current : Slugs.of(name);
        boolean taken = categories.findBySlug(base).filter(o -> !o.getId().equals(selfId)).isPresent();
        if (taken && explicit) {
            throw new DomainException(ErrorCode.CATEGORY_SLUG_ALREADY_EXISTS);
        }
        return taken ? Slugs.unique(base, s -> categories.findBySlug(s).filter(o -> !o.getId().equals(selfId)).isPresent()) : base;
    }

    // ------------------------------------------------------------------ responses

    private CategoryResponse node(Category c, Tree t, Map<UUID, Long> counts, boolean withChildren) {
        CategoryResponse b = mapper.toCategoryResponse(c);
        List<CategoryResponse> kids = withChildren
                ? t.childrenOf(c.getId()).stream().map(k -> node(k, t, counts, true)).toList() : List.of();
        return new CategoryResponse(b.id(), b.name(), b.slug(),
                c.getParentCategory() == null ? null : c.getParentCategory().getId(), b.sortOrder(),
                counts == null ? null : counts.getOrDefault(c.getId(), 0L).intValue(), kids, b.version());
    }

    private void flatten(List<Category> level, Tree t, Map<UUID, Long> counts, List<CategoryResponse> out) {
        for (Category c : level) {
            out.add(node(c, t, counts, false));
            flatten(t.childrenOf(c.getId()), t, counts, out);
        }
    }

    private Tree tree() {
        return new Tree(categories.findAll());
    }

    /** All categories indexed by id and by parent. */
    private static final class Tree {
        final Map<UUID, Category> byId = new HashMap<>();
        private final Map<UUID, List<Category>> children = new HashMap<>();
        private final List<Category> roots = new ArrayList<>();

        Tree(List<Category> all) {
            all.forEach(c -> byId.put(c.getId(), c));
            for (Category c : all) {
                if (c.getParentCategory() == null) {
                    roots.add(c);
                } else {
                    children.computeIfAbsent(c.getParentCategory().getId(), k -> new ArrayList<>()).add(c);
                }
            }
            roots.sort(ORDER);
            children.values().forEach(l -> l.sort(ORDER));
        }

        List<Category> childrenOf(UUID parentId) {
            return parentId == null ? roots : children.getOrDefault(parentId, List.of());
        }

        Category require(UUID id) {
            Category c = byId.get(id);
            if (c == null) {
                throw DomainException.notFound("Category");
            }
            return c;
        }

        Category requireParent(UUID id) {
            Category c = byId.get(id);
            if (c == null) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED, "Parent category does not exist",
                        Map.of("field", "parentId"));
            }
            return c;
        }

        Set<UUID> descendantIds(UUID id) {
            Set<UUID> out = new HashSet<>();
            for (Category c : childrenOf(id)) {
                out.add(c.getId());
                out.addAll(descendantIds(c.getId()));
            }
            return out;
        }
    }
}
