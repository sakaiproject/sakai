import { RubricsElement } from "./RubricsElement.js";
import { html, nothing } from "lit";
import { ifDefined } from "lit/directives/if-defined.js";
import "../sakai-rubric-criteria.js";
import "../sakai-rubric-criteria-readonly.js";
import "../sakai-rubric-edit.js";
import "../sakai-item-delete.js";
import "../sakai-rubric-pdf.js";
import { SharingChangeEvent } from "./SharingChangeEvent.js";

export class SakaiRubric extends RubricsElement {

  static properties = {

    rubric: { type: Object },
    siteId: { attribute: "site-id", type: String },
    enablePdfExport: { attribute: "enable-pdf-export", type: Boolean },

    _shareIcon: { state: true },
    _weightedIcon: { state: true },
    _savingWeighted: { state: true },
    _totalWeight: { state: true },
    _validWeight: { state: true },
    _maxPoints: { state: true },
    _minPoints: { state: true },
    _renderCriteria: { state: true },
  };

  constructor() {

    super();

    this.updateRubricOptions = {
      method: "PATCH",
      credentials: "include",
      headers: { "Content-Type": "application/json-patch+json" },
    };
  }

  set rubric(value) {

    const old = this._rubric;
    this._rubric = value;
    !this._rubric.criteria && (this._rubric.criteria = []);
    this.handleRefreshTotalWeight();
    this.handleDraftBtn();
    this.handleWeightBtn();
    this.handleShareBtn();
    this.requestUpdate("rubric", old);

    // If this is a newly created rubric, show the edit modal when the update's complete
    this.updateComplete.then(() => {

      if (value.new) {
        bootstrap.Collapse.getOrCreateInstance(this.querySelector(`#rubric-collapse-${value.id}`)).show();
      }
    });
  }

  get rubric() { return this._rubric; }

  matches(search) {

    const rubricTitle = this.querySelector(".rubric-name").textContent;
    const rubricAuthor = this.querySelector(".rubric-creator-name").textContent;
    const rubricSite = this.querySelector(".rubric-site-title").textContent;

    return rubricAuthor.toLowerCase().includes(search) ||
            rubricTitle.toLowerCase().includes(search) ||
            rubricSite.toLowerCase().includes(search);
  }

  shouldUpdate() { return super.shouldUpdate() && this.rubric; }

  firstUpdated() {

    const criteriaBlock = this.querySelector(".collapse");

    criteriaBlock.addEventListener("show.bs.collapse", e => {

      this._renderCriteria = true;

      e.stopPropagation();
      this.querySelector(".rubric-toggle span.fa").classList.replace("fa-chevron-right", "fa-chevron-down");
    });

    criteriaBlock.addEventListener("hide.bs.collapse", e => {

      this._renderCriteria = false;

      e.stopPropagation();
      this.querySelector(".rubric-toggle span.fa").classList.replace("fa-chevron-down", "fa-chevron-right");
    });
  }

  render() {

    return html`
      ${this.renderSaveError()}
      <div class="rubric-title">
        <div>
          <button type="button"
              class="btn btn-icon btn-sm rubric-toggle"
              data-bs-toggle="collapse"
              data-bs-target="#rubric-collapse-${this.rubric.id}"
              aria-controls="rubric-collapse-${this.rubric.id}"
              aria-expanded="false"
              title="${this.tr("toggle_details")} ${this.rubric.title}">
            <span class="fa fa-chevron-right"></span>
          </button>
          <span class="rubric-name">${this.rubric.title}</span>
          ${this.rubric.locked ? html`
            ${this.rubric.weighted ? html`
              <span
                tabindex="0"
                role="tooltip"
                title="${this.tr("weighted_status")}"
                aria-label="${this.tr("weighted_status")}"
                class="fa fa-percent icon-spacer">
              </span>
            ` : nothing }
            <span
              tabindex="0"
              role="tooltip"
              title="${this.rubric.title} ${this.tr("is_locked")}"
              aria-label="${this.rubric.title} ${this.tr("is_locked")}"
              class="locked fa fa-lock icon-spacer">
            </span>`
          : nothing}
          <sakai-rubric-edit
            id="rubric-edit-${this.rubric.id}"
            @update-rubric-title=${this.updateRubricTitle}
            @click=${el => el.stopPropagation()}
            .rubric=${this.rubric}
            class="icon-spacer">
          </sakai-rubric-edit>
          ${this.rubric.draft ? html`
            <span
              tabindex="0"
              role="tooltip"
              title="${this.tr("draft_info")}"
              aria-label="${this.tr("draft_info")}"
              class="highlight bold icon-spacer"
            >
              ${this.tr("draft_label")}
            </span>`
          : nothing}
        </div>

        <div class="d-none d-sm-block rubric-site-title">${this.rubric.siteTitle}</div>
        <div class="d-none d-sm-block rubric-creator-name">${this.rubric.creatorDisplayName}</div>
        <div class="d-none d-sm-block rubric-last-modified-by">${this.rubric.lastModifiedByDisplayName || this.tr("unknown_user")}</div>
        <div class="d-none d-sm-block">${this.rubric.formattedModifiedDate}</div>

        <div class="actions">
          ${!this.rubric.locked ? html`
            <div class="action-container">
              <button type="button"
                  class="btn btn-sm ${this._draftToggleDisabled ? "text-muted" : ""} draft"
                  aria-disabled="${this._draftToggleDisabled}"
                  title="${this.draftLabel}"
                  aria-label="${this.draftLabel}"
                  @click=${this.draftChange}>
                <span class="fa ${this.draftIcon}" aria-hidden="true"></span>
              </button>
            </div>
            <div class="action-container">
              <button type="button"
                  class="btn btn-sm weighted ${this._savingWeighted ? "text-muted" : ""}"
                  aria-disabled="${Boolean(this._savingWeighted)}"
                  title="${this.weightLabel}"
                  aria-label="${this.weightLabel}"
                  @click=${this.weightedChange}>
                <span class="fa ${this._weightedIcon}" aria-hidden="true"></span>
              </button>
            </div>`
          : nothing}
          <div class="action-container">
            <button type="button"
                class="btn btn-sm share"
                title="${this.tr(this.shareTitleKey, [ this.rubric.title ])}"
                aria-label="${this.tr(this.shareTitleKey, [ this.rubric.title ])}"
                @click=${this.sharingChange}>
              <span class="fa ${this._shareIcon}" aria-hidden="true"></span>
            </button>
          </div>
          <div class="action-container">
            <button type="button"
                class="btn btn-sm clone"
                title="${this.tr("copy")} ${this.rubric.title}"
                aria-label="${this.tr("copy")} ${this.rubric.title}"
                @click=${this.cloneRubric}>
              <span class="fa fa-copy" aria-hidden="true"></span>
            </button>
          </div>
          ${!this.rubric.locked ? html`
            <div class="action-container">
              <sakai-item-delete
                .rubric=${this.rubric}
                site-id="${this.siteId}"
                class="sakai-rubric">
              </sakai-item-delete>
            </div>`
          : nothing}
          ${this.enablePdfExport ? html`
            <div class="action-container">
              <sakai-rubric-pdf
                site-id="${this.siteId}"
                rubric-title="${this.rubric.title}"
                rubric-id="${this.rubric.id}">
              </sakai-rubric-pdf>
            </div>`
          : nothing}
        </div>
        ${this.rubric.locked ? html`
          <details class="rubric-usage">
            <summary><span>${this.tr("locked_usage")}</span></summary>
            <p class="rubric-usage-help">${this.tr("locked_usage_help")}</p>
            ${Object.keys(this.rubric.lockedBy || {}).length ? html`
              <dl class="rubric-usage-groups">
                ${Object.entries(this.rubric.lockedBy).map(([ toolId, titles ]) => html`
                  <dt>
                    ${this._i18n[`locked_tool_${toolId}`] || this.tr("locked_tool_other")}
                  </dt>
                  <dd>
                    <ul class="rubric-usage-items ${titles.length === 1 ? "list-unstyled" : ""}">
                      ${titles.map(title => html`<li>${title}</li>`)}
                    </ul>
                  </dd>
                `)}
              </dl>
            ` : html`<p class="rubric-usage-unavailable">${this.tr("locked_usage_unavailable")}</p>`}
          </details>
        ` : nothing}
      </div>

      <div class="collapse" id="rubric-collapse-${this.rubric.id}">
        ${this._renderCriteria ? html`
        <div class="rubric-details style-scope sakai-rubric" rubric-id="${this.rubric.id}">
          <div class="sak-banner-success d-none" aria-live="polite">${this.tr("saved_successfully")}</div>
          <div class="sak-banner-error d-none" aria-live="polite">${this.tr("save_failed")}</div>
          <div class="sak-banner-warn d-none invalid-weight-banner" aria-live="polite">${this.tr("draft_invalid_weight_publish")}${this.tr("total_weight_wrong")}</div>
          <sakai-rubric-criteria
            rubric-id="${this.rubric.id}"
            site-id="${this.rubric.ownerId}"
            .criteria="${this.rubric.criteria}"
            @weight-changed=${this.handleCriterionWeightChange}
            @refresh-total-weight=${this.handleRefreshTotalWeight}
            .weighted=${this.rubric.weighted}
            total-weight="${ifDefined(this._totalWeight)}"
            ?valid-weight="${this._validWeight}"
            max-points="${ifDefined(this._maxPoints)}"
            min-points="${ifDefined(this._minPoints)}"
            ?is-locked="${this.rubric.locked}"
            ?is-draft="${this.rubric.draft}">
          </sakai-rubric-criteria>
        </div>
        ` : nothing}
      </div>
    `;
  }

  cloneRubric(e) {

    e.stopPropagation();
    this.dispatchEvent(new CustomEvent("clone-rubric", { detail: this.rubric, bubbles: true, composed: true }));
  }

  patchRubric(patch) {
    return this.enqueueMutation(async () => {
      const url = `/api/sites/${this.rubric.ownerId}/rubrics/${this.rubric.id}`;
      const response = await fetch(url, {
        ...this.updateRubricOptions,
        headers: { ...this.updateRubricOptions.headers, "If-Match": `"${this.rubric.version}"` },
        body: JSON.stringify(patch),
      });
      return this.readSaveResponse(response);
    });
  }

  criterionWeightPatch() {
    return this.rubric.criteria.flatMap((criterion, index) => [
      { op: "test", path: `/criteria/${index}/id`, value: criterion.id },
      { op: "replace", path: `/criteria/${index}/weight`, value: this.toNumericWeight(criterion.weight) },
    ]);
  }

  updateRubricTitle(e) {

    this.patchRubric([ { op: "replace", path: "/title", value: e.detail } ])
      .then(() => {
        e.target.saved();
        this.rubric.title = e.detail;
        this.rubric.new = false;
        this.requestUpdate();
        this.updateOtherItems();
        this.dispatchEvent(new SharingChangeEvent());
      }).catch(error => e.target.reportSaveError(error));
  }

  saveCriterionWeights() {

    const prepared = this._prepareWeightedCriteriaForSave({ requireValid: !this.rubric.draft });
    if (!prepared.ok) {
      this._revealBanner(".invalid-weight-banner");
      return Promise.resolve();
    }

    const save = this.patchRubric(this.criterionWeightPatch());
    save.then(() => {
      this.renderRoot.querySelector("sakai-rubric-criteria")?.syncWeightInputsFromModel();
      this.dispatchEvent(new SharingChangeEvent());
      this._revealBanner(".sak-banner-success");
    }).catch(error => {
      this._restoreCriterionWeights(prepared.previousWeights);
      this.reportSaveError(error);
    });
    return save;
  }

  _prepareWeightedCriteriaForSave({ requireValid = false } = {}) {

    if (!this.rubric.weighted) {
      return { ok: true, previousWeights: null };
    }

    const criteriaEl = this.renderRoot.querySelector("sakai-rubric-criteria");
    criteriaEl?.flushWeightInputsToModel();
    this.handleRefreshTotalWeight();
    this.handleDraftBtn();

    if (requireValid && !this._validWeight) {
      return { ok: false, previousWeights: null };
    }

    const previousWeights = this.rubric.criteria.map(criterion => (
      { id: criterion.id, weight: criterion.weight }
    ));
    this.normalizeWeightsToHundred(this.rubric.criteria);
    this.handleRefreshTotalWeight();
    this.handleDraftBtn();
    this.requestUpdate();
    return { ok: true, previousWeights };
  }

  _restoreCriterionWeights(previousWeights) {

    if (!previousWeights) {
      return;
    }
    previousWeights.forEach(({ id, weight }) => {
      const criterion = this.rubric.criteria.find(candidate => candidate.id === id);
      if (criterion) {
        criterion.weight = weight;
      }
    });
    this.handleRefreshTotalWeight();
    this.handleDraftBtn();
    this.requestUpdate();
    this.renderRoot.querySelector("sakai-rubric-criteria")?.syncWeightInputsFromModel();
  }

  async _revealBanner(selector) {

    if (!this._renderCriteria) {
      this._renderCriteria = true;
      await this.updateComplete;
    }

    const collapseEl = this.renderRoot.querySelector(`#rubric-collapse-${this.rubric.id}`);
    if (collapseEl && !collapseEl.classList.contains("show")) {
      bootstrap.Collapse.getOrCreateInstance(collapseEl).show();
    }

    const banner = this.renderRoot.querySelector(selector);
    if (banner) {
      banner.classList.remove("d-none");
      setTimeout(() => banner.classList.add("d-none"), 5000);
    }
  }

  handleCriterionWeightChange(e) {

    const payload = e.detail;

    this.rubric.criteria = payload.criteria;
    const criterionModified = this.rubric.criteria.find(el => el.id === payload.criterionId);
    const oldValue = criterionModified.weight;

    criterionModified.weight = this.toNumericWeight(payload.value);
    if (oldValue === criterionModified.weight) {
      return;
    }

    const total = this.sumCriterionWeights(this.rubric.criteria);

    this._validWeight = this.areWeightsValid(total);
    this._totalWeight = this.roundWeight(total).toLocaleString(this.locale);
    this._maxPoints = this.getMaxPoints(this.rubric.criteria);
    this._minPoints = this.getMinPoints(this.rubric.criteria);
    this.requestUpdate();
    this.handleDraftBtn();
  }

  handleRefreshTotalWeight(e) {

    if (e && e.detail.criteria) {
      this.rubric.criteria = e.detail.criteria;
    }
    this.rubric.criteria.forEach(cr => {
      cr.weight = this.toNumericWeight(cr.weight);
    });
    const total = this.sumCriterionWeights(this.rubric.criteria);
    this._validWeight = this.areWeightsValid(total);
    this._totalWeight = this.roundWeight(total).toLocaleString(this.locale);
    this._maxPoints = this.getMaxPoints(this.rubric.criteria);
    this._minPoints = this.getMinPoints(this.rubric.criteria);
  }

  get _draftToggleDisabled() {

    return this.rubric.draft ? this.rubric.weighted && !this._validWeight : Boolean(this.rubric.associated);
  }

  draftChange() {

    // Validate drafts after reading the current inputs so invalid weights can show the warning.
    if (!this.rubric.draft && this.rubric.associated) {
      return;
    }

    const publishing = this.rubric.draft;
    const prepared = this._prepareWeightedCriteriaForSave({ requireValid: publishing });
    if (!prepared.ok) {
      this._revealBanner(".invalid-weight-banner");
      return;
    }

    const previousDraft = this.rubric.draft;
    this.rubric.draft = !previousDraft;

    this.patchRubric([
      { op: "replace", path: "/draft", value: this.rubric.draft },
      ...this.criterionWeightPatch(),
    ]).then(() => {
      this.renderRoot.querySelector("sakai-rubric-criteria")?.syncWeightInputsFromModel();
      this.handleDraftBtn();
      this.requestUpdate();
    }).catch(error => {
      this.rubric.draft = previousDraft;
      this._restoreCriterionWeights(prepared.previousWeights);
      this.handleDraftBtn();
      this.reportSaveError(error);
      this.requestUpdate();
    });
  }

  weightedChange() {
    if (this._savingWeighted) { return; }
    this._savingWeighted = true;
    const previousWeighted = this.rubric.weighted;
    const previousWeights = this.rubric.criteria.map(criterion => criterion.weight);
    this.rubric.weighted = !this.rubric.weighted;
    if (this.rubric.weighted) {
      if (!this.rubric.criteria.some(criterion => criterion.weight !== 0)) {
        // Initialize weights only when none have been configured.
        const firstCriterion = this.rubric.criteria.find(criterion => criterion.ratings?.length > 0);
        if (firstCriterion) { firstCriterion.weight = 100; }
      }
    }
    this.handleRefreshTotalWeight();
    this.patchRubric([
      { op: "replace", path: "/weighted", value: this.rubric.weighted },
      ...this.criterionWeightPatch(),
    ]).then(() => {
      this.handleWeightBtn();
      this.requestUpdate();
    }).catch(error => {
      this.rubric.weighted = previousWeighted;
      this.rubric.criteria.forEach((criterion, index) => criterion.weight = previousWeights[index]);
      this.handleRefreshTotalWeight();
      this.reportSaveError(error);
      this.requestUpdate();
    }).finally(() => this._savingWeighted = false);
  }

  sharingChange() {
    this.rubric.shared = !this.rubric.shared;
    this.patchRubric([ { op: "replace", path: "/shared", value: this.rubric.shared } ])
      .then(() => {
        this.dispatchEvent(new SharingChangeEvent());
        this.handleShareBtn();
      }).catch(error => this.reportSaveError(error));
  }

  handleDraftBtn() {

    if (this.rubric.draft) {
      this.draftIcon = "fa-eye-slash highlight";
      if (this.rubric.weighted) {
        if (!this._validWeight) {
          this.draftLabel = this.tr("draft_invalid_weight_publish") + this.tr("total_weight_wrong");
        } else {
          this.draftLabel = this.tr("draft_turn_off") + this.tr("draft_save_weights");
        }
      } else {
        this.draftLabel = this.tr("draft_turn_off");
      }
    } else {
      this.draftIcon = "fa-eye";
      if (this.rubric.associated) {
        this.draftLabel = this.tr("draft_in_use");
      } else if (this.rubric.weighted) {
        this.draftLabel = this.tr("draft_turn_on") + this.tr("draft_save_weights");
      } else {
        this.draftLabel = this.tr("draft_turn_on");
      }
    }
  }

  handleWeightBtn() {

    if (this.rubric.weighted) {
      this._weightedIcon = "fa-percent";
      this.weightLabel = this.tr("weighted_label");
    } else {
      this._weightedIcon = "fa-hashtag";
      this.weightLabel = this.tr("standard_label");
    }

    this.dispatchEvent(new SharingChangeEvent());
  }

  handleShareBtn() {

    if (this.rubric.shared) {
      this.shareTitleKey = "revoke";
      this._shareIcon = "fa-users";
    } else {
      this.shareTitleKey = "share";
      this._shareIcon = "fa-user";
    }
    this.shareValues = this.rubric.title;
  }

  updateOtherItems() {

    const sakaiItemDelete = this.querySelector("sakai-item-delete");
    if (sakaiItemDelete) {
      sakaiItemDelete.requestUpdate();
    }

    const sakaiRubricEdit = this.querySelector("sakai-rubric-edit");
    sakaiRubricEdit && sakaiRubricEdit.requestUpdate();

    const sakaiRubricPdf = this.querySelector("sakai-rubric-pdf");
    sakaiRubricPdf && sakaiRubricPdf.requestUpdate();
  }


  // SAK-47640 - Get the maximum and minimum possible grade of the whole rubric,
  // multiplying the max-min rating points of each criterion by the criterion weight, and adding them up
  getMaxPoints(criterions) {
    return this.getPoints(criterions, (...points) => Math.max(0, ...points));
  }

  getMinPoints(criterions) {
    return this.getPoints(criterions, Math.min);
  }

  getPoints(criterions, minOrMax) {

    let totalPoints = 0;

    criterions
    .filter(criterion => criterion.ratings.length > 0)
    .forEach(criterion => {
      totalPoints += minOrMax(...criterion.ratings.map(rating => {
        return rating.points * (this.rubric.weighted ? criterion.weight / 100 : 1);
      }));
    });
    return parseFloat(totalPoints).toLocaleString(this.locale);
  }
}
