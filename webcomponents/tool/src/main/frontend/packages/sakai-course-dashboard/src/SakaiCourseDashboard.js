import { html, nothing } from "lit";
import { styleMap } from "lit/directives/style-map.js";
import { SakaiElement } from "@sakai-ui/sakai-element";
import "@sakai-ui/sakai-widgets/sakai-widget-panel.js";
import "../sakai-course-header.js";
import "../sakai-course-overview.js";

const HERO_FULL = "full";
const HERO_WIDE = "wide";
const HERO_NARROW = "narrow";

export class SakaiCourseDashboard extends SakaiElement {

  static properties = {

    state: String,
    userId: { attribute: "user-id", type: String },
    siteId: { attribute: "site-id", type: String },
    editing: { type: Boolean },

    data: { state: true },
    _userWidgetFilters: { state: true },
    _availableWidgetCount: { state: true },
  };

  constructor() {

    super();

    this._availableWidgetCount = 0;
    this.loadTranslations({
      bundle: "dashboard",
      requiredKeys: [
        "hero_title",
        "hero_width",
        "hero_width_full",
        "hero_width_wide",
        "hero_width_narrow",
        "force_hero_width",
        "show_image",
        "widgets_available",
      ],
    });
  }

  connectedCallback() {

    super.connectedCallback();

    this._loadData();
    this._observeHeroContent();
  }

  disconnectedCallback() {

    this._heroResizeObserver?.disconnect();
    this._heroContent = undefined;
    super.disconnectedCallback();
  }

  updated() {

    this._observeHeroContent();
  }

  get _layoutEditable() {
    return this.data?.layoutEditable !== false;
  }

  get _siteEditable() {
    return Boolean(this.data?.siteEditable);
  }

  get _canEdit() {
    return this._layoutEditable || this._siteEditable;
  }

  _loadData() {

    const siteUrl = `/api/sites/${this.siteId}/dashboard`;
    const userFiltersUrl = this.userId ? `/api/users/${this.userId}/dashboard` : null;

    const sitePromise = fetch(siteUrl, { credentials: "include" })
      .then(r => {

        if (r.ok) {
          return r.json();
        }
        throw new Error(`Failed to get dashboard data from ${siteUrl}`);
      });

    const filtersPromise = userFiltersUrl
      ? fetch(userFiltersUrl, { credentials: "include" })
        .then(r => (r.ok ? r.json() : null))
        .catch(() => null)
      : Promise.resolve(null);

    Promise.all([ sitePromise, filtersPromise ])
      .then(([ siteData, userData ]) => {

        this.data = {
          ...siteData,
          heroWidth: this._normalizeHeroWidth(siteData.heroWidth),
          heroWidthForced: Boolean(siteData.heroWidthForced),
          showImage: siteData.showImage !== false,
          layoutEditable: siteData.layoutEditable !== false,
          siteEditable: Boolean(siteData.siteEditable),
        };
        this._userWidgetFilters = userData?.widgetFilters;
        this._updateAvailableWidgetCount();
      })
      .catch(error => console.error(error));
  }

  _normalizeHeroWidth(value) {

    if (value === HERO_FULL || value === HERO_WIDE || value === HERO_NARROW) {
      return value;
    }
    return HERO_FULL;
  }

  _updateAvailableWidgetCount() {

    if (!this.data?.widgets || !this.data?.widgetLayout) {
      this._availableWidgetCount = 0;
      return;
    }
    const inLayout = new Set((this.data.widgetLayout || []).map(t => (typeof t === "string" ? t : t?.id)).filter(Boolean));
    this._availableWidgetCount = (this.data.widgets || []).filter(id => id && !inLayout.has(id)).length;
  }

  widgetLayoutChanged(e) {

    if (!Array.isArray(e.detail?.layout)) {
      return;
    }
    this.data = { ...this.data, widgetLayout: e.detail.layout };
    if (typeof e.detail.availableCount === "number") {
      this._availableWidgetCount = e.detail.availableCount;
    } else {
      this._updateAvailableWidgetCount();
    }
  }

  _availableWidgetsChanged(e) {

    if (typeof e.detail?.count === "number") {
      this._availableWidgetCount = e.detail.count;
    }
  }

  overviewChanged(e) {

    e.stopPropagation();
    this.data = { ...this.data, overview: e.detail.content };
  }

  _bumpEditRevision() {

    this._editRevision = (this._editRevision || 0) + 1;
    return this._editRevision;
  }

  _isCurrentEditRevision(revision) {

    return revision === (this._editRevision || 0);
  }

  edit() {

    this.editing = !this.editing;
    if (this.editing) {
      this._bumpEditRevision();
    }
    this.imageBackup = this.data.image;
    this.overviewBackup = this.data.overview;
    this.programmeBackup = this.data.programme;
    this.widgetLayoutBackup = structuredClone(this.data.widgetLayout);
    this.heroWidthBackup = this.data.heroWidth;
    this.heroWidthForcedBackup = this.data.heroWidthForced;
    this.showImageBackup = this.data.showImage;
    this._heroWidthDirty = false;
  }

  cancel() {

    this._bumpEditRevision();
    this.editing = false;
    if (this.data.image !== this.imageBackup) {
      URL.revokeObjectURL(this.data.image);
    }
    this.data = {
      ...this.data,
      overview: this.overviewBackup,
      programme: this.programmeBackup,
      widgetLayout: structuredClone(this.widgetLayoutBackup),
      heroWidth: this.heroWidthBackup,
      heroWidthForced: this.heroWidthForcedBackup,
      showImage: this.showImageBackup,
      image: this.imageBackup,
    };
    this._updateAvailableWidgetCount();
    this.newImageBlob = undefined;
    this._heroWidthDirty = false;
    const programmeEl = document.getElementById("course-dashboard-programme");
    if (programmeEl) {
      programmeEl.textContent = this.data.programme ?? "";
    }
  }

  save() {

    this.editing = !this.editing;
    const saveRevision = this._editRevision || 0;

    const imageBlob = this.newImageBlob;
    this.newImageBlob = undefined;

    if (this._siteEditable && imageBlob) {

      const previewUrl = this.data.image;
      const fd = new FormData();
      fd.append("siteImage", imageBlob);

      const imageUrl = `/api/sites/${this.siteId}/image`;
      fetch(imageUrl, {
        method: "POST",
        body: fd,
      }).then(r => {

        if (!r.ok) {
          throw new Error(`Failed to update image for url ${imageUrl}`);
        }
        return r.text();
      })
      .then(newUrl => {

        if (!newUrl) {
          return;
        }
        const permanentUrl = `${newUrl}?version=${Math.random()}`;
        if (this.data?.image === previewUrl) {
          this.data = { ...this.data, image: permanentUrl };
        }
        if (this.imageBackup === previewUrl) {
          this.imageBackup = permanentUrl;
        }
        if (this.data?.image !== previewUrl && this.imageBackup !== previewUrl) {
          URL.revokeObjectURL(previewUrl);
        }
      })
      .catch(error => console.error(error.message));
    }

    const forced = Boolean(this.data.heroWidthForced);
    const heroWidthToSave = this._normalizeHeroWidth(this.data.heroWidth);
    const heroWidthBeforeSave = this.heroWidthBackup;
    const heroWidthForcedBeforeSave = Boolean(this.heroWidthForcedBackup);
    const clearingForce = this._siteEditable && heroWidthForcedBeforeSave && !forced;
    const data = {
      widgetLayout: this.data.widgetLayout,
      heroWidth: heroWidthToSave,
    };

    if (this._heroWidthDirty && !forced) {
      data.updateHeroWidth = true;
    }

    if (this._siteEditable) {
      data.overview = this.data.overview;
      data.programme = this.data.programme;
      data.showImage = Boolean(this.data.showImage);
      if (forced !== heroWidthForcedBeforeSave || (forced && heroWidthToSave !== heroWidthBeforeSave)) {
        data.updateSiteHeroWidth = true;
        data.heroWidthForced = forced;
      }
    }

    const url = `/api/sites/${this.siteId}/dashboard`;
    fetch(url, {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(data),
    }).then(r => {

      if (!r.ok) {
        throw new Error(`Failed to update dashboard for url ${url}`);
      }
      if (!this._isCurrentEditRevision(saveRevision)) {
        return undefined;
      }
      this._heroWidthDirty = false;
      if (clearingForce) {
        return this._reloadEffectiveHeroWidth(saveRevision);
      }
      return undefined;
    }).catch(error => {
      console.error(error.message);
      if (!this._isCurrentEditRevision(saveRevision)) {
        return;
      }
      this.data = {
        ...this.data,
        heroWidth: this._normalizeHeroWidth(heroWidthBeforeSave),
        heroWidthForced: heroWidthForcedBeforeSave,
      };
      this._heroWidthDirty = false;
    });
  }

  _reloadEffectiveHeroWidth(saveRevision) {

    const siteUrl = `/api/sites/${this.siteId}/dashboard`;
    return fetch(siteUrl, { credentials: "include" })
      .then(r => (r.ok ? r.json() : null))
      .then(siteData => {
        if (!siteData || !this._isCurrentEditRevision(saveRevision)) {
          return;
        }
        this.data = {
          ...this.data,
          heroWidth: this._normalizeHeroWidth(siteData.heroWidth),
          heroWidthForced: Boolean(siteData.heroWidthForced),
        };
      })
      .catch(error => console.error(error));
  }

  imageEdited(e) {

    this.data = { ...this.data, image: e.detail.url };
    this.newImageBlob = e.detail.blob;
    this.querySelector("sakai-course-header")?.requestUpdate();
  }

  programmeUpdated(e) {
    this.data.programme = e.target.innerText;
  }

  _heroWidthChanged(e) {

    this._heroWidthDirty = true;
    this.data = {
      ...this.data,
      heroWidth: this._normalizeHeroWidth(e.target.value),
    };
  }

  _showImageChanged(e) {

    this.data = { ...this.data, showImage: e.target.checked };
  }

  _heroWidthForcedChanged(e) {

    this.data = { ...this.data, heroWidthForced: e.target.checked };
  }

  shouldUpdate() {
    return this._i18n && this.data;
  }

  _widgetsAvailableLabel() {

    const count = this._availableWidgetCount;
    if (count <= 0) {
      return nothing;
    }
    const template = this._i18n.widgets_available || "{0} widgets available";
    return html`
      <span class="dashboard-widgets-available text-muted small">
        ${template.replace("{0}", String(count))}
      </span>
    `;
  }

  titleBlock() {

    return html`
      <div id="course-dashboard-title-and-edit-block">
        <div id="course-dashboard-title-block">
          <h2>${this.data.title}</h2>
          <div id="course-dashboard-programme"
              @input=${this.programmeUpdated}
              ?contenteditable=${this.editing && this._siteEditable}>${this.data.programme}</div>
        </div>
        <div id="course-dashboard-edit-block">
          ${this._widgetsAvailableLabel()}
          ${this._canEdit ? html`
            ${this.editing ? html`
              <button type="button"
                  id="course-dashboard-save"
                  class="btn btn-primary"
                  @click=${this.save}
                  title="${this._i18n.save_tooltip}"
                  aria-label="${this._i18n.save_tooltip}">
                ${this._i18n.save}
              </button>
              <button type="button"
                  id="course-dashboard-cancel"
                  class="btn btn-secondary"
                  @click=${this.cancel}
                  title="${this._i18n.cancel_tooltip}"
                  aria-label="${this._i18n.cancel_tooltip}">
                ${this._i18n.cancel}
              </button>
            ` : html`
              <button type="button"
                  id="course-dashboard-edit"
                  class="btn btn-icon"
                  @click=${this.edit}
                  title="${this._i18n.edit_tooltip}"
                  aria-label="${this._i18n.edit_tooltip}">
                <span class="si si-edit fs-5" aria-hidden="true"></span>
              </button>
            `}
          ` : nothing}
        </div>
      </div>
    `;
  }

  widgetPanel() {

    const heroWidth = this._normalizeHeroWidth(this.data?.heroWidth);

    return html`
      <sakai-widget-panel
        id="course-dashboard-widget-grid"
        hero-width="${heroWidth}"
        @changed=${this.widgetLayoutChanged}
        @available-changed=${this._availableWidgetsChanged}
        .widgetIds=${this.data.widgets}
        .layout=${this.data.widgetLayout}
        .widgetFilters=${this._userWidgetFilters}
        ?grades-reveal-on-click=${this.data.gradesRevealOnClick !== false}
        site-id="${this.siteId}"
        user-id="${this.userId}"
        ?editing=${this.editing && this._layoutEditable}>
        ${this._heroBlock()}
      </sakai-widget-panel>
    `;
  }

  _observeHeroContent() {

    const content = this.renderRoot?.querySelector(".course-dashboard-hero-content");
    if (content === this._heroContent) {
      return;
    }

    this._heroResizeObserver?.disconnect();
    this._heroContent = content;
    if (!content) {
      return;
    }

    this._heroResizeObserver ??= new ResizeObserver(([ entry ]) => {
      const panel = this.renderRoot.querySelector("#course-dashboard-widget-grid");
      const hero = entry.target.parentElement;
      // The content can grow independently of the fixed grid row, including after an image loads.
      const height = entry.contentRect.height + (hero.offsetHeight - hero.clientHeight);
      hero.style.setProperty("--sakai-widget-panel-hero-row-span", panel.heroRowSpan(height));
    });
    this._heroResizeObserver.observe(content);
  }

  _overviewEmpty() {

    if (this.editing && this._siteEditable) {
      return false;
    }
    if (!this.data?.overview) {
      return true;
    }
    const text = String(this.data.overview).replace(/<[^>]*>/g, "").replace(/&nbsp;/gi, " ").trim();
    return text.length === 0;
  }

  _heroVisible() {

    if (this.editing) {
      return true;
    }
    return this.data.showImage || !this._overviewEmpty();
  }

  _heroChrome() {

    const forced = Boolean(this.data.heroWidthForced);
    const canEditWidth = this._siteEditable || (this._layoutEditable && !forced);
    if (!this.editing || (!this._siteEditable && !canEditWidth)) {
      return nothing;
    }

    const width = this._normalizeHeroWidth(this.data.heroWidth);

    return html`
      <div class="course-dashboard-hero-chrome">
        <div class="course-dashboard-hero-chrome-title">${this._i18n.hero_title}</div>
        <div class="course-dashboard-hero-chrome-controls">
          ${canEditWidth ? html`
            <label class="course-dashboard-hero-control">
              <span class="course-dashboard-hero-control-label">${this._i18n.hero_width}</span>
              <select class="form-select form-select-sm"
                  .value=${width}
                  @change=${this._heroWidthChanged}
                  aria-label="${this._i18n.hero_width}">
                <option value="${HERO_WIDE}" ?selected=${width === HERO_WIDE}>${this._i18n.hero_width_wide}</option>
                <option value="${HERO_FULL}" ?selected=${width === HERO_FULL}>${this._i18n.hero_width_full}</option>
                <option value="${HERO_NARROW}" ?selected=${width === HERO_NARROW}>${this._i18n.hero_width_narrow}</option>
              </select>
            </label>
          ` : nothing}
          ${this._siteEditable ? html`
            <div class="form-check course-dashboard-hero-control">
              <input class="form-check-input"
                  type="checkbox"
                  id="course-dashboard-force-hero-width"
                  .checked=${forced}
                  @change=${this._heroWidthForcedChanged}>
              <label class="form-check-label" for="course-dashboard-force-hero-width">${this._i18n.force_hero_width}</label>
            </div>
            <div class="form-check course-dashboard-hero-control">
              <input class="form-check-input"
                  type="checkbox"
                  id="course-dashboard-show-image"
                  .checked=${Boolean(this.data.showImage)}
                  @change=${this._showImageChanged}>
              <label class="form-check-label" for="course-dashboard-show-image">${this._i18n.show_image}</label>
            </div>
          ` : nothing}
        </div>
      </div>
    `;
  }

  _heroImageCssUrl() {

    if (!this.data?.image) {
      return "";
    }
    const escaped = String(this.data.image).replace(/\\/g, "\\\\").replace(/"/g, "\\\"");
    return `url("${escaped}")`;
  }

  _heroBlock() {

    if (!this._heroVisible()) {
      return nothing;
    }

    const showImage = Boolean(this.data.showImage);
    const overviewEmpty = this._overviewEmpty();
    const heroWidth = this._normalizeHeroWidth(this.data.heroWidth);
    const editSite = this.editing && this._siteEditable;
    const heroImageUrl = showImage ? this._heroImageCssUrl() : "";

    return html`
      <section slot="hero"
          class="course-dashboard-hero"
          data-hero-width="${heroWidth}"
          ?data-show-image=${showImage}
          ?data-overview-empty=${overviewEmpty}
          style=${styleMap({ "--course-dashboard-hero-image": heroImageUrl || undefined })}>
        <div class="course-dashboard-hero-content">
          ${this._heroChrome()}
          <div class="course-dashboard-hero-media">
            ${showImage ? html`
              <div class="course-dashboard-hero-image">
                <div class="course-dashboard-media-block course-dashboard-image-block">
                  <sakai-course-header .site=${this.data} @image-edited=${this.imageEdited} ?editing=${editSite}></sakai-course-header>
                </div>
              </div>
            ` : nothing}
            ${overviewEmpty ? nothing : html`
              <div class="course-dashboard-hero-overview">
                <div class="course-dashboard-media-block course-dashboard-overview-block">
                  <sakai-course-overview @changed=${this.overviewChanged}
                      overview="${this.data.overview || ""}"
                      ?editing=${editSite}>
                  </sakai-course-overview>
                </div>
              </div>
            `}
          </div>
        </div>
      </section>
    `;
  }

  render() {

    return html`
      <div class="course-dashboard-container mt-2">
        ${this.titleBlock()}
        ${this.widgetPanel()}
      </div>
    `;
  }
}
