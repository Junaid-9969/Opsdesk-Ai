package com.opsdesk.kb.dto;

import com.opsdesk.kb.api.KbAudience;
import com.opsdesk.kb.api.KbStatus;
import java.util.UUID;

/** Query parameters of {@code GET /kb/articles}; bound by name from the query string. */
public class KbSearchParams {

    private String q;
    private UUID categoryId;
    private String tag;
    private KbStatus status;
    private KbAudience audience;
    private Boolean mine;
    private String sort;
    private Integer page;
    private Integer size;

    public String getQ() { return q; }
    public void setQ(String q) { this.q = q; }
    public UUID getCategoryId() { return categoryId; }
    public void setCategoryId(UUID categoryId) { this.categoryId = categoryId; }
    public String getTag() { return tag; }
    public void setTag(String tag) { this.tag = tag; }
    public KbStatus getStatus() { return status; }
    public void setStatus(KbStatus status) { this.status = status; }
    public KbAudience getAudience() { return audience; }
    public void setAudience(KbAudience audience) { this.audience = audience; }
    public Boolean getMine() { return mine; }
    public void setMine(Boolean mine) { this.mine = mine; }
    public String getSort() { return sort; }
    public void setSort(String sort) { this.sort = sort; }
    public Integer getPage() { return page; }
    public void setPage(Integer page) { this.page = page; }
    public Integer getSize() { return size; }
    public void setSize(Integer size) { this.size = size; }
}
