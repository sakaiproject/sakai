import { RubricsElement } from "./RubricsElement.js";
import { html, nothing } from "lit";
import { unsafeHTML } from "lit/directives/unsafe-html.js";
import { repeat } from "lit/directives/repeat.js";
import { ifDefined } from "lit/directives/if-defined.js";
import "../sakai-rubric-edit.js";
import "../sakai-item-delete.js";
import "../sakai-rubric-criterion-edit.js";
import "../sakai-rubric-criterion-rating-edit.js";
import { SharingChangeEvent } from "./SharingChangeEvent.js";
import { tr } from "./SakaiRubricsLanguage.js";
import "@sakai-ui/sakai-reorderer/sakai-reorderer.js";

export class SakaiRubricCriteria extends RubricsElement {

  static properties = {

    rubricId: { attribute: "rubric-id", type: String },
    siteId: { attribute: "site-id", type: String },
    criteria: { type: Array },
    weighted: { type: Boolean },
    totalWeight: { attribute: "total-weight", type: String },
    validWeight: { attribute: "valid-weight", type: Boolean },
    maxPoints: { attribute: "max-points", type: String },
    minPoints: { attribute: "min-points", type: String },
    isLocked: { attribute: "is-locked", type: Boolean },
    isDraft: { attribute: "is-draft", type: Boolean },
    _newRating: { state: true },
    _savingWeights: { state: true },
  };

  _weightTimers = new Map();

  _criteriaReordered(e) {

    this.criteria = e.detail.reorderedIds.map(id => this.criteriaMap.get(parseInt(id)));

    // Focus the moved criterion's drag handle
    this.updateComplete.then(() => {

      this.querySelectorAll("sakai-reorderer").forEach(el => el.requestUpdate());
      this.querySelector(`[data-criterion-id="${e.detail.data.criterionId}"] .drag-handle`).focus();
    });

    // Reordering doesn't really care about the weight changes, but the event does get the criteria to update in the parent rubric object
    this.dispatchEvent(new CustomEvent("refresh-total-weight", { detail: { criteria: this.criteria } }));

    const url = `/api/sites/${this.siteId}/rubrics/${this.rubricId}/criteria/sort`;
    this.enqueueMutation(() => fetch(url, {
      method: "PUT",
      headers: { "Content-Type": "application/json", "If-Match": `"${this.closest("sakai-rubric").rubric.version}"` },
      credentials: "include",
      body: JSON.stringify(e.detail.reorderedIds),
    })
    .then(r => this.readSaveResponse(r)))
    .catch(error => this.reportSaveError(error));
  }

  _ratingsReordered(e) {

    e.stopPropagation();

    const criterionId = e.detail.data.criterionId;
    const criterion = this.criteria.find(c => c.id == criterionId);

    // Reorder the ratings based on the sort result
    criterion.ratings = e.detail.reorderedIds.map(id => criterion.ratings.find(r => r.id == id));
    this.requestUpdate();

    // Focus the moved rating's drag handle
    this.updateComplete.then(() => {
      this.querySelector(`[data-rating-id="${e.detail.data.ratingId}"] .drag-handle`).focus();
    });

    const url = `/api/sites/${this.siteId}/rubrics/${this.rubricId}/criteria/${criterionId}/ratings/sort`;
    this.enqueueMutation(() => fetch(url, {
      method: "PUT",
      headers: { "Content-Type": "application/json", "If-Match": `"${this.closest("sakai-rubric").rubric.version}"` },
      credentials: "include",
      body: JSON.stringify(e.detail.reorderedIds),
    })
    .then(r => this.readSaveResponse(r)))
    .catch(error => this.reportSaveError(error));
  }

  letShareKnow() { this.dispatchEvent(new SharingChangeEvent()); }

  _handleSortedRatings(e) {

    e && e.stopPropagation();

    const criterionId = e.target.dataset.criterionId;
    const criterion = this.criteria.find(c => c.id == criterionId);

    const sortedIds = Array.from(this.querySelectorAll(`#cr-table-${criterionId} .rating-item`)).map(r => r.dataset.ratingId);

    // Reorder the ratings based on the sort result
    criterion.ratings = sortedIds.map(id => criterion.ratings.find(r => r.id == id));

    const url = `/api/sites/${this.siteId}/rubrics/${this.rubricId}/criteria/${criterionId}/ratings/sort`;
    this.enqueueMutation(() => fetch(url, {
      method: "PUT",
      headers: { "Content-Type": "application/json", "If-Match": `"${this.closest("sakai-rubric").rubric.version}"` },
      credentials: "include",
      body: JSON.stringify(sortedIds),
    })
    .then(r => this.readSaveResponse(r)))
    .catch(error => this.reportSaveError(error));
  }

  saveRating(e) {

    e.stopPropagation();

    const { criterionId, rating } = e.detail;
    const { title, description, points } = rating;
    const draft = this._newRating;
    this.enqueueMutation(async () => {
      const criterion = this.criteriaMap.get(Number(criterionId));
      if (!criterion) {
        throw new Error(`Criterion ${criterionId} was removed before saving the rating`);
      }

      const position = rating.id == null ? Math.min(draft.position, criterion.ratings.length) : null;
      const path = position != null ? `?position=${position}` : `/${rating.id}`;
      const url = `/api/sites/${this.siteId}/rubrics/${this.rubricId}/criteria/${criterionId}/ratings${path}`;
      const response = await fetch(url, {
        credentials: "include",
        headers: { "Content-Type": "application/json", "If-Match": `"${this.closest("sakai-rubric").rubric.version}"` },
        method: "POST",
        body: JSON.stringify({ ...rating, title, description, points }),
      });
      const saved = await this.readSaveResponse(response);
      if (position != null) {
        const current = this.criteriaMap.get(criterion.id);
        if (current && !current.ratings.some(r => r.id === saved.id)) {
          current.ratings.splice(position, 0, saved);
        }
      } else {
        Object.assign(criterion.ratings.find(r => r.id == saved.id), saved);
      }
      e.target.saved();
      this.requestUpdate();
      this.updateComplete.then(() => this.renderRoot.querySelector(`#criterion-ratings-reorderer-${criterion.id}`).requestUpdate());
      this.letShareKnow();
      this.dispatchEvent(new CustomEvent("refresh-total-weight", { detail: { criteria: this.criteria } }));
    }).catch(error => e.target.reportSaveError(error));
  }

  deleteCriterion(e) {

    e.stopPropagation();
    const index = this.criteria.findIndex(c => c.id === e.detail.id);
    this.criteria.splice(index, 1);
    this.criteriaMap.delete(e.detail.id);
    this.requestUpdate();
    this.updateComplete.then(() => this.querySelector("sakai-reorderer").requestUpdate());
    this.letShareKnow();
    this.dispatchEvent(new CustomEvent("refresh-total-weight", { detail: { criteria: this.criteria } }));
  }

  _queueWeightChange(e) {

    const input = e.target;
    input.setCustomValidity(Number.isFinite(this.parseWeightInput(input.value)) ? "" : this.tr("invalid_weight_number"));
    clearTimeout(this._weightTimers.get(input));
    this._weightTimers.set(input, setTimeout(() => {
      this._weightTimers.delete(input);
      this.emitWeightChanged(e);
    }, 500));
  }

  emitWeightChanged(e) {

    if (!e.target.validity.valid) {
      return;
    }
    const value = this.parseWeightInput(e.target.value);
    const id = parseInt(e.target.getAttribute("data-criterion-id"));
    if (isNaN(id)) {
      return;
    }
    this.letShareKnow();
    this.dispatchEvent(new CustomEvent("weight-changed", { detail: { criterionId: id, value, criteria: this.criteria } }));
    this.requestUpdate();
  }

  flushWeightInputsToModel() {

    const inputs = this.renderRoot.querySelectorAll("input[data-criterion-id]");
    for (const input of inputs) {
      if (!input.reportValidity()) {
        return false;
      }
    }

    // Include pending edits in the save without firing the same change again later.
    this._weightTimers.forEach(timer => clearTimeout(timer));
    this._weightTimers.clear();

    let changed = false;
    inputs.forEach(input => {
      const id = parseInt(input.getAttribute("data-criterion-id"));
      if (Number.isNaN(id)) {
        return;
      }
      const criterion = this.criteria.find(c => c.id === id);
      if (!criterion) {
        return;
      }
      if (input.value === this.formatWeightForInput(criterion.weight)) {
        return;
      }
      criterion.weight = this.parseWeightInput(input.value);
      changed = true;
    });
    if (changed) {
      this.dispatchEvent(new CustomEvent("refresh-total-weight", { detail: { criteria: this.criteria } }));
      this.requestUpdate();
    }
    return true;
  }

  syncWeightInputsFromModel() {

    this.criteria.forEach(criterion => {
      const input = this.renderRoot.querySelector(`#weight_input_${criterion.id}`);
      if (!input || this._weightTimers.has(input) || !input.validity.valid) {
        return;
      }
      input.value = this.formatWeightForInput(criterion.weight);
    });
  }

  addRating(e) {

    const { criterionId, ratingPos } = e.currentTarget.dataset;
    this._newRating = {
      criterion: this.criteriaMap.get(Number(criterionId)),
      position: Number(ratingPos),
      rating: { title: this.tr("default_rating_title"), description: "", points: 0 },
    };
  }

  deleteRating(e) {

    e.stopPropagation();

    const criterion = this.criteriaMap.get(parseInt(e.detail.criterionId));

    if (!criterion) {
      console.error(`No criterion found with id ${e.detail.criterionId}`);
      return;
    }

    const url = `/api/sites/${this.siteId}/rubrics/${this.rubricId}/criteria/${e.detail.criterionId}/ratings/${e.detail.id}`;
    this.enqueueMutation(() => fetch(url, {
      method: "DELETE",
      headers: { "If-Match": `"${criterion.ratings.find(r => r.id == e.detail.id).version}"` },
      credentials: "include",
    })
    .then(r => this.readSaveResponse(r)))
    .then(c => {

      // The current weight may be lost because comes from DB and the UI can have a different value.
      c.weight = criterion.weight;

      Object.assign(criterion, c);
      this.requestUpdate();
      this.updateComplete.then(() => this.querySelector(`#criterion-ratings-reorderer-${e.detail.criterionId}`).requestUpdate());
      this.letShareKnow();
      this.dispatchEvent(new CustomEvent("refresh-total-weight", { detail: { criteria: this.criteria } }));
    })
    .catch(error => this.reportSaveError(error));
  }

  // SAK-47640 - Get the maximum and minimum possible grade of the criterion,
  // multiplying the max-min rating points of the criterion by the criterion weight
  getCriterionMaxPoints(criterionId) {
    return this.getCriterionPoints(criterionId, Math.max);
  }

  getCriterionMinPoints(criterionId) {
    return this.getCriterionPoints(criterionId, Math.min);
  }

  getCriterionPoints(criterionId, minOrMax) {

    const criterion = this.criteria.find(c => c.id == criterionId);

    const divisor = this.weightDivisor(this.criteria);
    const points = criterion.ratings.map(rating => this.weightedPoints(rating.points, criterion.weight, divisor));

    return minOrMax(...points).toLocaleString(this.locale);
  }

  cloneCriterion(e) {

    const url = `/api/sites/${this.siteId}/rubrics/${this.rubricId}/criteria/${e.currentTarget.dataset.criterionId}/copy`;
    this.enqueueMutation(() => fetch(url, {
      method: "POST",
      credentials: "include",
      headers: { "Content-Type": "application/json", "If-Match": `"${this.closest("sakai-rubric").rubric.version}"` },
    })
    .then(r => this.readSaveResponse(r)))
    .then(clone => this.createCriterionResponse(clone))
    .catch(error => this.reportSaveError(error));
  }

  createCriterionResponse(nc) {

    this.criteria.push(nc);
    this.criteriaMap.set(nc.id, nc);
    this.dispatchEvent(new CustomEvent("refresh-total-weight", { detail: { criteria: this.criteria } }));

    // Add the criterion to the rubric
    this.requestUpdate();
    this.updateComplete.then(() => this.querySelector("sakai-reorderer").requestUpdate());
  }

  criterionEdited(e) {

    const criterion = this.criteriaMap.get(e.detail.id);
    criterion.version = e.detail.version;
    criterion.title = e.detail.title;
    criterion.description = e.detail.description;
    criterion.new = false;
    this.requestUpdate();

    const del = this.querySelector(`sakai-item-delete[criterion-id="${e.detail.id}"]`);
    del.criterion = criterion;
    del.requestUpdate();
    const edit = this.querySelector(`sakai-rubric-criterion-edit[id="criterion-edit-${e.detail.id}"]`);
    edit.criterion = criterion;
    edit.requestUpdate();
  }

  saveWeights() {

    if (this._savingWeights || (!this.isDraft && !this.validWeight)) {
      return;
    }
    this._savingWeights = true;

    const parentRubric = this.closest("sakai-rubric");
    if (parentRubric) {
      parentRubric.saveCriterionWeights().finally(() => this._savingWeights = false);
    } else {
      console.error("Parent rubric not found");
    }
  }

  createCriterion(e, empty = false) {

    const url = `/api/sites/${this.siteId}/rubrics/${this.rubricId}/criteria/default${empty ? "Empty" : ""}`;
    this.enqueueMutation(() => fetch(url, {
      method: "POST",
      credentials: "include",
      headers: { "Content-Type": "application/json", "If-Match": `"${this.closest("sakai-rubric").rubric.version}"` },
    })
    .then(r => this.readSaveResponse(r)))
    .then(nc => this.createCriterionResponse(nc))
    .catch(error => this.reportSaveError(error));
  }

  openEditWithKeyboard(e) {

    if (e.keyCode == 32) {
      this.cloneCriterion(e);
    }
  }

  isRatingRemovable(criterion) {
    return criterion.ratings.length > 1;
  }

  updated(changedProperties) {

    super.updated(changedProperties);

    if (changedProperties.has("criteria")) {
      this.criteriaMap = new Map(this.criteria.map(c => [ c.id, c ]));
    }
  }

  _renderAddRatingButton(c, pos = 0) {

    return html`
      <button data-criterion-id="${c.id}"
          aria-label="${this.tr("add_rating")} ${c.title}"
          title="${this.tr("add_rating")} ${c.title}"
          @click=${this.addRating}
          data-rating-pos="${pos}">
        <span class="fa fa-plus"></span>
      </button>
    `;
  }

  render() {

    const divisor = this.weightDivisor(this.criteria);
    return html`
      ${this.renderSaveError()}
      ${this._newRating ? html`
        <sakai-rubric-criterion-rating-edit
            criterion-id="${this._newRating.criterion.id}"
            .rating=${this._newRating.rating}
            .criterionRemoved=${!this.criteriaMap.has(this._newRating.criterion.id)}
            minpoints="${ifDefined(this._newRating.criterion.pointrange?.low)}"
            maxpoints="${ifDefined(this._newRating.criterion.pointrange?.high)}"
            @save-rating=${this.saveRating}
            @draft-closed=${() => this._newRating = null}>
        </sakai-rubric-criterion-rating-edit>
      ` : nothing }
      <sakai-reorderer drop-class="criterion-row" @reordered=${this._criteriaReordered}>
        <div data-rubric-id="${this.rubricId}" class="criterion style-scope sakai-rubric-criterion">
        ${repeat(this.criteria, c => c.id, c => html`
          ${this.isCriterionGroup(c) ? html`
            <div id="criterion_row_${c.id}" data-criterion-id="${c.id}" data-reorderable-id="${c.id}" class="criterion-row criterion-group">
              <div class="criterion-detail criterion-title">
                <h4 class="criterion-title d-flex align-items-center">
                  <div>
                    <span tabindex="0"
                        title="${this.tr("drag_order")}"
                        data-criterion-id="${c.id}"
                        aria-label="${this.tr("drag_to_reorder_label")}"
                        class="drag-handle reorder-icon si si-drag-handle fs-3">
                    </span>
                  </div>
                  <div class="ms-1">${c.title}</div>
                  <div>
                    <sakai-rubric-criterion-edit
                        id="criterion-edit-${c.id}"
                        @criterion-edited=${this.criterionEdited}
                        site-id="${this.siteId}"
                        rubric-id="${this.rubricId}"
                        .criterion=${c}
                        ?is-criterion-group="${true}">
                    </sakai-rubric-criterion-edit>
                  </div>
                </h4>
                <p>${unsafeHTML(c.description)}</p>
              </div>
              <div class="criterion-actions">
                ${!this.isLocked ? html`
                  <button type="button" data-criterion-id="${c.id}" title="${this.tr("copy")} ${c.title}" aria-label="${this.tr("copy")} ${c.title}" class="btn btn-sm clone" @click="${this.cloneCriterion}">
                    <span class="fa fa-copy" aria-hidden="true"></span>
                  </button>
                  <sakai-item-delete criterion-id="${c.id}" site-id="${this.siteId}" .criterion=${c} rubric-id="${this.rubricId}" @delete-item=${this.deleteCriterion}></sakai-item-delete>
                ` : nothing }
              </div>
            </div>
          ` : html`
            <div id="criterion_row_${c.id}" data-criterion-id="${c.id}" data-reorderable-id="${c.id}" class="criterion-row">
              <div class="criterion-detail">
                <h4 class="criterion-title d-flex align-items-center">
                  <div>
                    <span tabindex="0"
                        title="${this.tr("drag_order")}"
                        data-criterion-id="${c.id}"
                        aria-label="${this.tr("drag_to_reorder_label")}"
                        class="drag-handle reorder-icon si si-drag-handle fs-3">
                    </span>
                  </div>
                  <div class="ms-1">${c.title}</div>
                  <div>
                    <sakai-rubric-criterion-edit
                        id="criterion-edit-${c.id}"
                        @criterion-edited=${this.criterionEdited}
                        site-id="${this.siteId}"
                        rubric-id="${this.rubricId}"
                        .criterion=${c}>
                    </sakai-rubric-criterion-edit>
                  </div>
                </h4>
                <p>
                  ${unsafeHTML(c.description)}
                </p>
                ${this.weighted ? html`
                  <div class="weight-field">
                    ${!this.isLocked ? html`
                      <div class="field-item form-group input-group-sm ${this.validWeight ? "" : "weight-error"}">
                        <label
                          for="weight_input_${c.id}"
                          class="form-control-label"
                          title="${!this.validWeight ? tr("total_weight_wrong") : ""}"
                        >
                          <sr-lang key="weight">Weight</sr-lang>
                        </label>
                        <input
                          id="weight_input_${c.id}"
                          data-criterion-id="${c.id}"
                          type="text"
                          class="form-control"
                          placeholder="0.0"
                          @input="${this._queueWeightChange}"
                          value="${this.formatWeightForInput(c.weight)}"
                          title="${!this.validWeight ? tr("total_weight_wrong") : ""}"
                        >
                        <span class="form-control-label"
                          title="${!this.validWeight ? tr("total_weight_wrong") : ""}"
                        >
                          <sr-lang key="percent_sign">%</sr-lang>
                        </span>
                      </div>
                    ` : nothing }
                    <div class="field-item">
                      <span>${this.tr("min_max_points", [ this.getCriterionMinPoints(c.id), this.getCriterionMaxPoints(c.id) ])}</span>
                    </div>
                  </div>
                ` : nothing }
                ${!this.isLocked ? html`
                  <div class="add-criterion-item">
                    ${this._renderAddRatingButton(c)}
                  </div>
                ` : nothing }
              </div>
              <div class="criterion-ratings">
                <sakai-reorderer id="criterion-ratings-reorderer-${c.id}" class="rating-reorderer" @reordered=${this._ratingsReordered} horizontal>
                  <div id="cr-table-${c.id}" class="cr-table" data-criterion-id="${c.id}">
                  ${repeat(c.ratings, r => r.id, (r, i) => html`
                    <div class="rating-item"
                        data-criterion-id="${c.id}"
                        data-rating-id="${r.id}"
                        data-reorderable-id="${r.id}"
                        id="rating_item_${r.id}">
                      <h5 class="criterion-item-title">
                        ${r.title}
                        <sakai-rubric-criterion-rating-edit
                          criterion-id="${c.id}"
                          @save-rating=${this.saveRating}
                          @delete-rating=${this.deleteRating}
                          minpoints="${ifDefined(c.pointrange?.low)}"
                          maxpoints="${ifDefined(c.pointrange?.high)}"
                          .rating=${r}
                          ?removable="${ this.isRatingRemovable(c) }"
                          ?is-locked="${this.isLocked}">
                        </sakai-rubric-criterion-rating-edit>
                      </h5>
                      <div class="div-description">
                        <p>
                        ${r.description}
                        </p>
                      </div>
                      <span class="points">
                        ${this.weighted && r.points !== 0 ? html`
                          <b>
                            (${this.formatWeightedPoints(this.weightedPoints(r.points, c.weight, divisor))})
                          </b>
                        ` : nothing }
                        ${parseFloat(r.points).toLocaleString(this.locale)} <sr-lang key="points">Points</sr-lang>
                      </span>
                      ${!this.isLocked ? html`
                        <div class="add-criterion-item">
                          ${this._renderAddRatingButton(c, i + 1)}
                        </div>
                        <span tabindex="0"
                            data-criterion-id="${c.id}"
                            data-rating-id="${r.id}"
                            title="${this.tr("drag_order")}"
                            aria-label="${this.tr("drag_to_reorder_label")}"
                            aria-describedby="rubrics-reorder-info"
                            class="drag-handle reorder-icon sideways si si-drag-handle">
                        </span>
                      ` : nothing }
                    </div>
                  `)}
                  </div>
                </sakai-reorderer>
              </div>
              ${!this.isLocked ? html`
                <div class="criterion-actions">
                  <button type="button" 
                    data-criterion-id="${c.id}" 
                    title="${this.tr("copy")} ${c.title}" 
                    aria-label="${this.tr("copy")} ${c.title}" 
                    class="btn clone fa fa-copy"
                    @keyup="${this.openEditWithKeyboard}" 
                    @click="${this.cloneCriterion}">
                  </button>
                  <sakai-item-delete criterion-id="${c.id}" site-id="${this.siteId}" .criterion=${c} rubric-id="${this.rubricId}" @delete-item=${this.deleteCriterion}></sakai-item-delete>
                </div>
              ` : nothing }
            </div>
          `}
        `)}
        </div>
      </sakai-reorderer>
      ${!this.weighted ? html `
        <div class="rubric-totals mb-3">
          <span class="fw-bold">${this.tr("total_grade")}</span> ${this.maxPoints}
        </div>
      ` : nothing }
      ${!this.isLocked ? html`
        <div class="action-buttons">
          ${this.weighted ? html`
            <div class="card mb-3 p-2 w-25">
              <div class="d-flex justify-content-between align-items-center mb-2">
                <span class="fw-bold">${this.tr("total_weight")}</span>
                <span class="${!this.validWeight ? "text-danger" : ""}">${this.totalWeight}%</span>
              </div>
              <div class="d-flex justify-content-between align-items-center">
                <span class="fw-bold">${this.tr("total_grade")}</span>
                <span>${this.maxPoints}</span>
              </div>
            </div>
            <div id="weight-save-help-${this.rubricId}"
                class="weight-save-help ${!this.isDraft && !this.validWeight ? "sak-banner-warn" : ""}"
                role="status">${!this.isDraft && !this.validWeight ? this.tr("published_invalid_weights") : nothing}</div>
            <button type="button" class="btn btn-link save-weights"
                @click="${this.saveWeights}"
                aria-describedby=${ifDefined(!this.isDraft && !this.validWeight ? `weight-save-help-${this.rubricId}` : undefined)}
                ?disabled=${this._savingWeights || (!this.isDraft && !this.validWeight)}>
              <span class="add fa fa-save" aria-hidden="true"></span>
              ${this._i18n.save_weights}
            </button>
          ` : nothing }
          <button class="btn-link add-criterion" @click="${this.createCriterion}">
            <span class="add fa fa-plus" aria-hidden="true"></span>
            ${this._i18n.add_criterion}
          </button>
          <button class="btn-link add-empty-criterion" @click="${event => this.createCriterion(event, true)}">
            <span class="add fa fa-plus" aria-hidden="true"></span>
            ${this._i18n.add_criterion_group}
          </button>
        </div>
        ${this.isDraft ? html`
        <div class="sak-banner-warn margin-bottom">${this._i18n.draft_info}</div>
        ` : nothing }
      ` : html`
        <div class="sak-banner-warn margin-bottom">${this._i18n.locked_warning}</div>
      `}
      <br>
    `;
  }
}
