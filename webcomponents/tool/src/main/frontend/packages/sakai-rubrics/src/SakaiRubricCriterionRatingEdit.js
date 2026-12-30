import { RubricsElement } from "./RubricsElement.js";
import { html, nothing } from "lit";
import { ifDefined } from "lit/directives/if-defined.js";

export class SakaiRubricCriterionRatingEdit extends RubricsElement {

  static properties = {

    rating: { type: Object },
    criterionId: { attribute: "criterion-id", type: String },
    criterionRemoved: { type: Boolean },
    removable: { attribute: "removable", type: Boolean },
    isLocked: { attribute: "is-locked", type: Boolean },
    minpoints: { type: Number },
    maxpoints: { type: Number },
    _creating: { state: true },
  };

  get _editorId() {
    return this.rating.id ?? `new-${this.criterionId}`;
  }

  firstUpdated() {

    const modal = this.renderRoot.querySelector(`#edit-criterion-rating-${this._editorId}`);

    modal.addEventListener("shown.bs.modal", () => {

      this.closest(".rating-item")?.setAttribute("draggable", "false");
      this.closest(".criterion-row")?.setAttribute("draggable", "false");
      this.renderRoot.querySelector(`#rating-title-edit-${this._editorId}`).select();
    });

    modal.addEventListener("hide.bs.modal", event => {
      if (this._creating) event.preventDefault();
    });

    modal.addEventListener("hidden.bs.modal", () => {
      this.closest(".rating-item")?.setAttribute("draggable", "true");
      this.closest(".criterion-row")?.setAttribute("draggable", "true");
      if (this.rating.id == null) {
        bootstrap.Modal.getInstance(modal).dispose();
        this.dispatchEvent(new CustomEvent("draft-closed"));
      }
    });

    if (this.rating.id == null) {
      bootstrap.Modal.getOrCreateInstance(modal).show();
    }
  }

  render() {

    return html`
      <button class="btn btn-icon"
          ?hidden=${this.rating.id == null}
          type="button"
          data-bs-toggle="modal"
          data-bs-target="#edit-criterion-rating-${this._editorId}"
          aria-controls="edit-criterion-rating-${this._editorId}"
          aria-expanded="false"
          title="${this._i18n.edit_rating} ${this.rating.title}"
          aria-label="${this._i18n.edit_rating} ${this.rating.title}">
        <span class="si si-edit" aria-hidden="true"></span>
      </button>

      <div class="modal modal-sm ${this.rating.id == null ? "" : "fade"}"
          id="edit-criterion-rating-${this._editorId}"
          tabindex="-1"
          data-bs-backdrop="static"
          aria-labelledby="edit-criterion-rating-${this._editorId}-label"
          aria-hidden="true">
        <div class="modal-dialog">
          <div class="modal-content">
            <div class="modal-header">
              <h5 class="modal-title fs-5" id="edit-criterion-rating-${this._editorId}-label">${this.rating.title}</h5>
              <button type="button" class="btn-close" ?disabled=${this._creating} data-bs-dismiss="modal" aria-label="${this._i18n.close_dialog}"></button>
            </div>
            <div class="modal-body">
              ${this.criterionRemoved ? html`
                <div class="sak-banner-error" role="alert">${this.tr("rating_criterion_removed")}</div>
              ` : this.renderSaveError()}
              <div class="d-flex">
                <div class="">
                  <label class="label-rubrics form-label" for="rating-title-edit-${this._editorId}">${this._i18n.rating_title}</label>
                  <input type="text"
                      id="rating-title-edit-${this._editorId}"
                      class="form-control"
                      .value=${this.rating.title}
                      maxlength="255">
                </div>
                <div class="ms-auto points ${this.isLocked ? "d-none" : ""}">
                  <label class="label-rubrics form-label" for="rating-points-${this._editorId}">${this._i18n.points}</label>
                  <input type="text" inputmode="decimal" required
                      id="rating-points-${this._editorId}"
                      class="form-control hide-input-arrows"
                      name="quantity"
                      .value=${this.rating.points.toLocaleString(this.locale, { useGrouping: false, numberingSystem: "latn" })}
                      min="${ifDefined(this.minpoints)}"
                      max="${ifDefined(this.maxpoints)}">
                </div>
              </div>
              <div class="form-group">
                <label class="label-rubrics" for="rating-description-${this._editorId}">${this._i18n.rating_description}</label>
                <textarea name="rating-description-${this._editorId}" id="rating-description-${this._editorId}" class="form-control" .value=${this.rating.description}></textarea>
              </div>
            </div>
            <div class="modal-footer">
              <button class="btn btn-xs btn-primary" title="${this._i18n.save} ${this.rating.title}" ?disabled=${this._creating || this.criterionRemoved} @click=${this._saveEdit}>
                ${this._i18n.save}
              </button>
              ${!this.isLocked && this.rating.id != null ? html`
                <button class="btn btn-secondary delete" title="${this.removeButtonTitle()}" ?disabled="${!this.removable}" @click=${this.deleteRating}>${this._i18n.remove_label}</button>
              ` : nothing }
              <button class="btn btn-secondary btn-xs cancel" title="${this._i18n.cancel}" ?disabled=${this._creating} data-bs-dismiss="modal" @click=${this.cancelEdit}>
                ${this._i18n.cancel}
              </button>
            </div>
          </div>
        </div>
      </div>
    `;
  }

  resetFields() {

    this.renderRoot.querySelector(`#rating-title-edit-${this._editorId}`).value = this.rating.title;
    this.renderRoot.querySelector(`#rating-points-${this._editorId}`).value = this.rating.points.toLocaleString(this.locale, { useGrouping: false, numberingSystem: "latn" });
    this.renderRoot.querySelector(`#rating-description-${this._editorId}`).value = this.rating.description;
  }

  cancelEdit(e) {

    e.stopPropagation();
    this._saveError = null;
    this.resetFields();
  }

  _saveEdit(e) {

    e.stopPropagation();

    if (this._creating) return;

    const pointsInput = this.renderRoot.querySelector(`#rating-points-${this._editorId}`);
    // Accept the Sakai locale's decimal separator, retaining native number/range validation.
    const decimalSeparator = (1.1).toLocaleString(this.locale, { numberingSystem: "latn" }).charAt(1);
    const numberInput = document.createElement("input");
    numberInput.type = "number";
    numberInput.required = true;
    numberInput.step = "any";
    numberInput.min = pointsInput.getAttribute("min") ?? "";
    numberInput.max = pointsInput.getAttribute("max") ?? "";
    numberInput.value = pointsInput.value.trim().replace(decimalSeparator, ".");
    pointsInput.setCustomValidity(numberInput.validity.valueMissing || numberInput.validity.badInput
      ? this.tr("rating_points_required") : numberInput.validationMessage);
    if (!this.isLocked && !pointsInput.reportValidity()) {
      return;
    }

    const rating = {
      ...this.rating,
      title: this.renderRoot.querySelector(`#rating-title-edit-${this._editorId}`).value,
      description: this.renderRoot.querySelector(`#rating-description-${this._editorId}`).value,
      criterionId: this.criterionId,
    };

    if (!this.isLocked) {

      const points = numberInput.valueAsNumber;
      // Check points value. Blank breaks things.
      if (isFinite(points)) {
        // Round user input to two digits.
        rating.points = Number(points.toFixed(2));
      } // Else, previous saved score or default one will be used.
    }

    this._creating = this.rating.id == null;
    this.requestUpdate();
    this.dispatchEvent(new CustomEvent("save-rating", { detail: { rating, criterionId: this.criterionId } }));

  }

  reportSaveError(error) {
    this._creating = false;
    super.reportSaveError(error);
  }

  saved() {
    this._creating = false;
    this._saveError = null;
    this.resetFields();
    this.requestUpdate();
    bootstrap.Modal.getInstance(this.renderRoot.querySelector(`#edit-criterion-rating-${this._editorId}`))?.hide();
  }

  deleteRating(e) {

    e.stopPropagation();

    this.rating.criterionId = this.criterionId;
    this.dispatchEvent(new CustomEvent("delete-rating", { detail: this.rating }));
    bootstrap.Modal.getInstance(this.renderRoot.querySelector(`#edit-criterion-rating-${this._editorId}`)).hide();
  }

  removeButtonTitle() {

    return this.removable ? `${this._i18n.remove_label} ${this.rating.title}`
      : this._i18n.remove_rating_disabled;
  }
}
