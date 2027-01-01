/* ==========================================================================
   DocMind Backend — Documentation Portal Interactive Controller
   Works cleanly offline (file://) with zero external dependencies.
   ========================================================================== */
(() => {
  "use strict";

  const STORAGE_THEME_KEY = "docmind-docs-theme";
  const root = document.documentElement;

  /* ------------------------------------------------------------------
     1. Theme toggle (persisted in localStorage, respects OS preference)
     ------------------------------------------------------------------ */
  const themeBtn = document.getElementById("themeToggle");
  const themeLabel = document.getElementById("themeLabel");
  const themeIcon = document.getElementById("themeIcon");

  const applyTheme = (theme) => {
    const resolved = theme === "light" ? "light" : "dark";
    root.setAttribute("data-theme", resolved);
    if (themeLabel) themeLabel.textContent = resolved === "dark" ? "Light" : "Dark";
    if (themeIcon) {
      themeIcon.innerHTML =
        resolved === "dark"
          ? '<circle cx="12" cy="12" r="4"/><path d="M12 2v2m0 16v2M4.93 4.93l1.41 1.41m11.32 11.32 1.41 1.41M2 12h2m16 0h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41"/>'
          : '<path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"/>';
    }
    try {
      localStorage.setItem(STORAGE_THEME_KEY, resolved);
    } catch (_) {
      /* ignore storage errors in restricted file:// contexts */
    }
  };

  let initialTheme = "dark";
  try {
    const saved = localStorage.getItem(STORAGE_THEME_KEY);
    if (saved === "light" || saved === "dark") {
      initialTheme = saved;
    } else if (window.matchMedia && window.matchMedia("(prefers-color-scheme: light)").matches) {
      initialTheme = "light";
    }
  } catch (_) {
    /* ignore */
  }
  applyTheme(initialTheme);

  if (themeBtn) {
    themeBtn.addEventListener("click", () => {
      const next = root.getAttribute("data-theme") === "dark" ? "light" : "dark";
      applyTheme(next);
    });
  }

  /* ------------------------------------------------------------------
     2. Reading progress bar
     ------------------------------------------------------------------ */
  const progressBar = document.getElementById("readingProgress");
  const updateProgress = () => {
    if (!progressBar) return;
    const scrollTop = window.scrollY || root.scrollTop;
    const docHeight = root.scrollHeight - root.clientHeight;
    const pct = docHeight > 0 ? Math.min(100, (scrollTop / docHeight) * 100) : 0;
    progressBar.style.width = `${pct.toFixed(1)}%`;
  };
  window.addEventListener("scroll", updateProgress, { passive: true });
  updateProgress();

  /* ------------------------------------------------------------------
     3. Mobile sidebar drawer
     ------------------------------------------------------------------ */
  const sidebar = document.getElementById("sidebar");
  const backdrop = document.getElementById("sidebarBackdrop");
  const menuToggle = document.getElementById("menuToggle");

  const setDrawerOpen = (open) => {
    if (!sidebar || !backdrop) return;
    sidebar.classList.toggle("open", open);
    backdrop.classList.toggle("open", open);
    if (menuToggle) menuToggle.setAttribute("aria-expanded", String(open));
  };

  if (menuToggle) {
    menuToggle.addEventListener("click", () => setDrawerOpen(!sidebar.classList.contains("open")));
  }
  if (backdrop) {
    backdrop.addEventListener("click", () => setDrawerOpen(false));
  }
  document.querySelectorAll(".nav-link").forEach((link) => {
    link.addEventListener("click", () => setDrawerOpen(false));
  });

  /* ------------------------------------------------------------------
     4. Scroll-spy active sidebar link + reveal animations
     ------------------------------------------------------------------ */
  const navLinks = Array.from(document.querySelectorAll(".nav-link[data-section]"));
  const sections = navLinks
    .map((link) => document.getElementById(link.dataset.section))
    .filter(Boolean);

  if ("IntersectionObserver" in window) {
    const spyObserver = new IntersectionObserver(
      (entries) => {
        entries.forEach((entry) => {
          if (entry.isIntersecting) {
            const id = entry.target.id;
            navLinks.forEach((l) => l.classList.toggle("active", l.dataset.section === id));
          }
        });
      },
      { rootMargin: "-20% 0px -65% 0px", threshold: 0.01 }
    );
    sections.forEach((sec) => spyObserver.observe(sec));

    const revealObserver = new IntersectionObserver(
      (entries, obs) => {
        entries.forEach((entry) => {
          if (entry.isIntersecting) {
            entry.target.classList.add("in-view");
            obs.unobserve(entry.target);
          }
        });
      },
      { threshold: 0.06, rootMargin: "0px 0px -40px 0px" }
    );
    document.querySelectorAll(".reveal").forEach((el) => revealObserver.observe(el));
  } else {
    document.querySelectorAll(".reveal").forEach((el) => el.classList.add("in-view"));
  }

  /* ------------------------------------------------------------------
     5. Sidebar live search across nav items & endpoints
     ------------------------------------------------------------------ */
  const searchInput = document.getElementById("sidebarSearch");
  const searchClear = document.getElementById("searchClear");
  const searchMeta = document.getElementById("searchMeta");
  const allEndpoints = Array.from(document.querySelectorAll(".endpoint"));

  const applySidebarSearch = () => {
    if (!searchInput) return;
    const q = searchInput.value.trim().toLowerCase();
    if (searchClear) searchClear.classList.toggle("visible", q.length > 0);

    let navMatches = 0;
    navLinks.forEach((link) => {
      const text = (link.textContent + " " + (link.dataset.keywords || "")).toLowerCase();
      const match = !q || text.includes(q);
      link.classList.toggle("hidden-by-search", !match);
      if (match) navMatches++;
    });

    if (q) {
      let epMatches = 0;
      allEndpoints.forEach((ep) => {
        const hay = ep.textContent.toLowerCase();
        const match = hay.includes(q);
        ep.classList.toggle("hidden-by-filter", !match);
        if (match) epMatches++;
      });
      if (searchMeta) {
        searchMeta.textContent = `${navMatches} sections · ${epMatches} endpoints match`;
      }
    } else {
      applyEndpointTagFilter();
      if (searchMeta) searchMeta.textContent = "";
    }
  };

  if (searchInput) {
    searchInput.addEventListener("input", applySidebarSearch);
  }
  if (searchClear) {
    searchClear.addEventListener("click", () => {
      searchInput.value = "";
      applySidebarSearch();
      searchInput.focus();
    });
  }

  document.addEventListener("keydown", (e) => {
    if ((e.key === "/" && document.activeElement?.tagName !== "INPUT" && document.activeElement?.tagName !== "TEXTAREA") ||
        ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "k")) {
      if (searchInput) {
        e.preventDefault();
        setDrawerOpen(true);
        searchInput.focus();
      }
    } else if (e.key === "Escape") {
      setDrawerOpen(false);
    }
  });

  /* ------------------------------------------------------------------
     6. Copy-to-clipboard with fallback for file:// pages
     ------------------------------------------------------------------ */
  const copyText = async (text) => {
    if (navigator.clipboard && window.isSecureContext) {
      try {
        await navigator.clipboard.writeText(text);
        return true;
      } catch (_) {
        /* fallback below */
      }
    }
    const ta = document.createElement("textarea");
    ta.value = text;
    ta.setAttribute("readonly", "");
    ta.style.position = "fixed";
    ta.style.opacity = "0";
    document.body.appendChild(ta);
    ta.select();
    let ok = false;
    try {
      ok = document.execCommand("copy");
    } catch (_) {
      ok = false;
    }
    document.body.removeChild(ta);
    return ok;
  };

  document.querySelectorAll(".code-block").forEach((block) => {
    const btn = block.querySelector(".copy-btn");
    const code = block.querySelector("pre code");
    if (!btn || !code) return;
    btn.addEventListener("click", async () => {
      const ok = await copyText(code.textContent || "");
      const original = btn.innerHTML;
      btn.classList.add("copied");
      btn.innerHTML = ok
        ? '<svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="3"><polyline points="20 6 9 17 4 12"/></svg>Copied'
        : "Select manually";
      setTimeout(() => {
        btn.classList.remove("copied");
        btn.innerHTML = original;
      }, 1800);
    });
  });

  /* ------------------------------------------------------------------
     7. Endpoint accordions, tag filter, expand/collapse all, and tabs
     ------------------------------------------------------------------ */
  let activeTag = "all";

  function applyEndpointTagFilter() {
    allEndpoints.forEach((ep) => {
      const tag = ep.dataset.tag || "";
      const visible = activeTag === "all" || tag === activeTag;
      ep.classList.toggle("hidden-by-filter", !visible);
    });
  }

  allEndpoints.forEach((ep) => {
    const summary = ep.querySelector(".endpoint-summary");
    if (summary) {
      summary.addEventListener("click", () => {
        const willOpen = !ep.classList.contains("open");
        ep.classList.toggle("open", willOpen);
        summary.setAttribute("aria-expanded", String(willOpen));
      });
    }

    const tabBtns = Array.from(ep.querySelectorAll(".tab-btn"));
    const tabPanels = Array.from(ep.querySelectorAll(".tab-panel"));
    tabBtns.forEach((btn) => {
      btn.addEventListener("click", () => {
        const target = btn.dataset.tab;
        tabBtns.forEach((b) => b.classList.toggle("active", b === btn));
        tabPanels.forEach((p) => p.classList.toggle("active", p.dataset.panel === target));
      });
    });
  });

  document.querySelectorAll(".ep-filter-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      activeTag = btn.dataset.epFilter || "all";
      document.querySelectorAll(".ep-filter-btn").forEach((b) => b.classList.toggle("active", b === btn));
      applyEndpointTagFilter();
    });
  });

  const expandAllBtn = document.getElementById("expandAllEndpoints");
  const collapseAllBtn = document.getElementById("collapseAllEndpoints");
  if (expandAllBtn) {
    expandAllBtn.addEventListener("click", () => {
      allEndpoints.forEach((ep) => {
        if (!ep.classList.contains("hidden-by-filter")) {
          ep.classList.add("open");
          ep.querySelector(".endpoint-summary")?.setAttribute("aria-expanded", "true");
        }
      });
    });
  }
  if (collapseAllBtn) {
    collapseAllBtn.addEventListener("click", () => {
      allEndpoints.forEach((ep) => {
        ep.classList.remove("open");
        ep.querySelector(".endpoint-summary")?.setAttribute("aria-expanded", "false");
      });
    });
  }

  /* ------------------------------------------------------------------
     8. Configuration table search
     ------------------------------------------------------------------ */
  const configFilter = document.getElementById("configFilter");
  if (configFilter) {
    const configRows = Array.from(document.querySelectorAll("#configTable tbody tr"));
    configFilter.addEventListener("input", () => {
      const q = configFilter.value.trim().toLowerCase();
      configRows.forEach((row) => {
        row.classList.toggle("hidden-row", Boolean(q) && !row.textContent.toLowerCase().includes(q));
      });
    });
  }

  /* ------------------------------------------------------------------
     9. ErrorCode matrix filter (class pills + text search)
     ------------------------------------------------------------------ */
  let errorClassFilter = "all";
  const errorSearch = document.getElementById("errorFilter");
  const errorRows = Array.from(document.querySelectorAll("#errorTable tbody tr"));

  const applyErrorFilter = () => {
    const q = (errorSearch?.value || "").trim().toLowerCase();
    errorRows.forEach((row) => {
      const cls = row.dataset.httpClass || "";
      const classMatch = errorClassFilter === "all" || cls === errorClassFilter;
      const textMatch = !q || row.textContent.toLowerCase().includes(q);
      row.classList.toggle("hidden-row", !(classMatch && textMatch));
    });
  };

  document.querySelectorAll(".err-filter-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      errorClassFilter = btn.dataset.errFilter || "all";
      document.querySelectorAll(".err-filter-btn").forEach((b) => b.classList.toggle("active", b === btn));
      applyErrorFilter();
    });
  });
  if (errorSearch) {
    errorSearch.addEventListener("input", applyErrorFilter);
  }

  /* ------------------------------------------------------------------
     10. Interactive RAG Pipeline Step Highlighter
     ------------------------------------------------------------------ */
  const ragSteps = [
    {
      title: "User Question Arrives",
      desc: "POST /chat/ask (or /chat/stream) validates ChatRequest with Jakarta Validation (@NotBlank, max 4000 chars, optional UUID conversationId, documentIds filter, topK 1..20, similarityThreshold 0.0..1.0)."
    },
    {
      title: "Load Bounded History",
      desc: "If conversationId is present, ChatServiceImpl loads at most the 10 most recent messages (DESC query + reverse to ASC) and skips persisted SYSTEM rows to stay within token budgets."
    },
    {
      title: "Embed & Cosine Search",
      desc: "VectorStore embeds the query via OpenAI text-embedding-3-small (1536 dims) and executes HNSW cosine similarity search in pgvector with safe FilterExpressionBuilder documentId filtering."
    },
    {
      title: "Prompt-Injection-Safe Grounding",
      desc: "Retrieved chunks are capped at 2000 chars, sanitized, stripped of nested <context> tags, and wrapped in <context>...</context> as untrusted data. Optional user systemPrompt is appended strictly as lower-priority style preferences."
    },
    {
      title: "LLM Generation / SSE Stream",
      desc: "ChatClient invokes the configured model (default: llama3.2 via Ollama, or gpt-4o-mini via OpenAI; temperature 0.2). Streaming emits SSE events in order: metadata (conversationId, model, sources) -> token* -> done (or error). Upstream failures map cleanly to 502 AI_SERVICE_ERROR."
    },
    {
      title: "Persist History & Return Citations",
      desc: "Both USER and ASSISTANT turns are persisted to chat_messages (with serialized JSON SourceCitation list) outside the LLM call transaction; API returns ChatResponse with chunkId, documentId, filename, snippet, and score."
    }
  ];

  const ragSvgNodes = Array.from(document.querySelectorAll("#ragDiagram .svg-node[data-step]"));
  const stepNumEl = document.getElementById("ragStepNum");
  const stepTitleEl = document.getElementById("ragStepTitle");
  const stepDescEl = document.getElementById("ragStepDesc");
  const prevBtn = document.getElementById("ragPrev");
  const nextBtn = document.getElementById("ragNext");
  const playBtn = document.getElementById("ragPlay");

  let currentStep = 0;
  let playTimer = null;

  const renderRagStep = (index) => {
    currentStep = (index + ragSteps.length) % ragSteps.length;
    ragSvgNodes.forEach((node) => {
      const idx = Number(node.dataset.step);
      node.classList.toggle("step-active", idx === currentStep);
      node.classList.toggle("step-dim", idx !== currentStep);
    });
    if (stepNumEl) stepNumEl.textContent = String(currentStep + 1);
    if (stepTitleEl) stepTitleEl.textContent = ragSteps[currentStep].title;
    if (stepDescEl) stepDescEl.textContent = ragSteps[currentStep].desc;
  };

  const stopAutoPlay = () => {
    if (playTimer) {
      clearInterval(playTimer);
      playTimer = null;
    }
    if (playBtn) {
      playBtn.classList.remove("active");
      playBtn.textContent = "Auto Play";
    }
  };

  ragSvgNodes.forEach((node) => {
    node.addEventListener("click", () => {
      stopAutoPlay();
      renderRagStep(Number(node.dataset.step));
    });
  });

  if (prevBtn) {
    prevBtn.addEventListener("click", () => {
      stopAutoPlay();
      renderRagStep(currentStep - 1);
    });
  }
  if (nextBtn) {
    nextBtn.addEventListener("click", () => {
      stopAutoPlay();
      renderRagStep(currentStep + 1);
    });
  }
  if (playBtn) {
    playBtn.addEventListener("click", () => {
      if (playTimer) {
        stopAutoPlay();
      } else {
        playBtn.classList.add("active");
        playBtn.textContent = "Pause";
        playTimer = setInterval(() => renderRagStep(currentStep + 1), 2400);
      }
    });
  }

  if (ragSvgNodes.length > 0) {
    renderRagStep(0);
  }
})();
