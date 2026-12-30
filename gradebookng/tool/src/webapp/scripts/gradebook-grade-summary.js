/**************************************************************************************
 *                    Gradebook Grade Summary  Javascript                                      
 *************************************************************************************/

/**************************************************************************************
 * A GradebookGradeSummary to encapsulate all the grade summary content behaviours 
 */
function GradebookGradeSummary($content, blockout, modalTitle) {
  var self = this;
  this.$content = $content;

  this.blockout = blockout || false;

  this.modalTitle = modalTitle || false;

  this.studentId = this.$content.find("[data-studentid]").data("studentid");

  this.setupCategoryToggles();
  this.setupPopovers();

  this.$modal = this.$content.closest(".gb-modal-dialog");

  if (this.$modal.length > 0 && this.$modal.is(":visible")) {
    this.setupWicketModal();
  } else {
    setTimeout($.proxy(function() {
      this.$modal = this.$content.closest(".gb-modal-dialog");
      if (this.$modal.length > 0 && this.$modal.is(":visible")) {
        this.setupWicketModal();
      } else {
        this.setupStudentView();
      }
    }, this));
  }

  new MutationObserver(() => $(".wicket-top-modal").each((i, el) => self.positionModalAtTop($(el))))
  .observe(document.body, { childList: true, subtree: true });

};


GradebookGradeSummary.prototype.setupWicketModal = function() {
    this.updateTitle();
    this.setupTabs();
    this.setupStudentNavigation();
    this.setupFixedFooter();
    this.setupTableSorting();
    this.setupMask();
    this.setupModalPrint();
    this.bindModalClose();
};


GradebookGradeSummary.prototype.updateTitle = function() {
  if (this.modalTitle) {
    this.$modal.find(".gb-modal-title").html(this.modalTitle);
  }
};


GradebookGradeSummary.prototype.setupTabs = function() {
  var self = this;
  // if blockout, then confirmation required when changing tabs
  if (this.blockout) {
    var $otherTab = this.$content.find(".nav.nav-tabs li:not(.active) a");
    var $cloneOfTab = $otherTab.clone();

    $otherTab.hide();
    $cloneOfTab.attr("href", "javascript:void(0)").removeAttr("id");
    $cloneOfTab.insertAfter($otherTab);
    $cloneOfTab.click(function(event) {
      event.stopPropagation();

      var $confirmationModal = $($("#studentGradeSummaryCloseConfirmationTemplate").html());
      $confirmationModal.on("click", ".btn-student-summary-continue", function() {
        $otherTab.trigger("click");
      });
      self.$modal.append($confirmationModal);
      const modal = new bootstrap.Modal($confirmationModal).toggle();
      $confirmationModal[0].addEventListener("hidden.bs.modal", function() {
        $confirmationModal.remove();
        $cloneOfTab.focus();
      });
      $confirmationModal[0].addEventListener("shown.bs.modal", function() {
        $confirmationModal.find(".btn-student-summary-cancel").focus();
      });
    });
  }
};


GradebookGradeSummary.prototype.setupCategoryToggles = function() {
  this.$content.find(".gb-summary-category-toggle").click(function() {
    var $toggle = $(this);
    if ($toggle.is(".collapsed")) {
      $toggle.closest("tbody").next(".gb-summary-assignments-tbody").find(".gb-summary-grade-row").show();
    } else {
      $toggle.closest("tbody").next(".gb-summary-assignments-tbody").find(".gb-summary-grade-row").hide();
    }
    $toggle.toggleClass("collapsed");
  });

  this.$content.find(".gb-summary-expand-all").click(function() {
    $(".gb-summary-category-toggle.collapsed").trigger("click");
  });
  this.$content.find(".gb-summary-collapse-all").click(function() {
    $(".gb-summary-category-toggle:not(.collapsed)").trigger("click");
  });
};


GradebookGradeSummary.prototype.setupStudentNavigation = function() {
  var $showPrevious = this.$content.find(".gb-summary-previous-student");
  var $showNext = this.$content.find(".gb-summary-next-student");
  var $done = this.$content.find(".gb-summary-close");

  var currentStudentIndex = GbGradeTable.rowForStudent(this.studentId);

  const column = GbGradeTable.instance.getColumn("0");

  const studentsAsRendered = column.getCells().map(cell => cell.getValue());

  var previousStudentId, nextStudentId;
  if (currentStudentIndex > 0) {
    previousStudentId = studentsAsRendered[currentStudentIndex - 1].userId;
  }
  if (currentStudentIndex < studentsAsRendered.length - 1) {
    nextStudentId = studentsAsRendered[currentStudentIndex + 1].userId;
  } 

  if (previousStudentId) {
    $showPrevious.click(function() {
      GbGradeTable.viewGradeSummary(previousStudentId);
    });
  } else {
    $showPrevious.hide();
  }

  if (nextStudentId) {
    $showNext.click(function() {
      GbGradeTable.viewGradeSummary(nextStudentId);
    });    
  } else {
    $showNext.hide();
  }
};


GradebookGradeSummary.prototype.setupFixedFooter = function() {
  // do this by setting the height of the tab content to leave room for the navigation
  var $tabPane = this.$content.find(".gb-summary-grade-panel");

  // reset height
  $tabPane.removeAttr("style");

  if (this.$modal.height() > $(window).height()) {
    var $contentPane =  this.$modal.find(".gb-grade-summary-content");

    var paddingSize = 100; // modal padding and modal content padding/margins (yep... fudged)

    var height = $tabPane.height() - (this.$modal.height() - $(window).height()) - ($contentPane.height() - this.$modal.height()) - paddingSize;

    $tabPane.height(Math.max(200, height));
  }
};


GradebookGradeSummary.prototype.setupMask = function() {
  var $mask = this.$modal.closest(".gb-modal-overlay");
  if (this.blockout) {
    // Darken the mask
    $mask.removeClass("gb-modal-overlay-transparent");
    // Blur the grades behind the inline dialog, keeping the dialog itself clear.
    document.querySelectorAll("#grades-toolbar-1, #gradebookGradesToolbar, #gradeTableWrapper, #gradeTableCaption")
      .forEach(element => element.classList.add("gb-blur"));
  } else {
    $mask.addClass("gb-modal-overlay-transparent");
    GradebookGradeSummaryUtils.clearBlur();
  }
};


GradebookGradeSummary.prototype.bindModalClose = function() {
  var self = this;

  if (self.blockout) {
    self.$content.find(".gb-summary-fake-close").show();
    self.$content.find(".gb-summary-close").hide();
  } else {
    self.$content.find(".gb-summary-fake-close").hide();
    self.$content.find(".gb-summary-close").show();
  }

  function showConfirmation(event) {
    if (self.blockout) {
      event.preventDefault();
      event.stopPropagation();

      var $confirmationModal = $($("#studentGradeSummaryCloseConfirmationTemplate").html());
      $confirmationModal.on("click", ".btn-student-summary-continue", function() {
        self.$modal.find(".gb-summary-close").trigger("click");
      });
      self.$modal.append($confirmationModal);
      const modal = new bootstrap.Modal($confirmationModal).toggle();
      $confirmationModal[0].addEventListener("hidden.bs.modal", function() {
        $confirmationModal.remove();
        self.$content.find(".gb-summary-fake-close").focus();
      });
      $confirmationModal[0].addEventListener("shown.bs.modal", function() {
        $confirmationModal.find(".btn-student-summary-cancel").focus();
      });

      return false;
    }
  }

  const dialog = self.$modal[0];
  // Wicket 10 binds Ajax handlers externally; intercept before they close the dialog.
  if (dialog._gradeSummaryCloseHandler) {
    dialog.removeEventListener("click", dialog._gradeSummaryCloseHandler, true);
    dialog.removeEventListener("keydown", dialog._gradeSummaryCloseHandler, true);
  }
  dialog._gradeSummaryCloseHandler = event => {
    // Dialogs opened from the summary, such as statistics, are nested inside it and close themselves.
    if (event.target.closest(".gb-modal-dialog") !== dialog) return;
    const closeClick = event.type === "click"
      && event.target.closest(".gb-modal-close, .gb-summary-fake-close");
    const escape = event.type === "keydown" && event.key === "Escape";
    if (self.blockout && (closeClick || escape)) {
      event.stopImmediatePropagation();
      const confirmation = dialog.querySelector(".gb-grade-summary-close-confirmation");
      if (escape && confirmation) {
        event.preventDefault();
        bootstrap.Modal.getInstance(confirmation)?.hide();
      } else {
        showConfirmation(event);
      }
    }
  };
  dialog.addEventListener("click", dialog._gradeSummaryCloseHandler, true);
  dialog.addEventListener("keydown", dialog._gradeSummaryCloseHandler, true);
};


GradebookGradeSummary.prototype.setupPopovers = function() {

  this.$content[0].querySelectorAll('[data-bs-toggle="popover"]').forEach(el => {
    (new bootstrap.Popover(el));
  });
};


GradebookGradeSummary.prototype.setupModalPrint = function() {
    var self = this;

    var $button = this.$content.find(".gb-summary-print");
    $button.off("click").on("click", function() {
      self._print(
        self.$modal.find(".gb-modal-title")[0].outerHTML,
        self.$content.find(".gb-summary-grade-panel")[0].outerHTML,
        self.$content);
    });
};


GradebookGradeSummary.prototype.setupStudentView = function() {
  var self = this;
  self.setupTableSorting();

  var $button = $("body").find(".portletBody .gb-summary-print");
  $button.off("click").on("click", function() {
    self._print(
      $("body").find(".portletBody h2:first")[0].outerHTML,
      $("body").find("#studentGradeSummary")[0].outerHTML,
      $("body"));
  });
};


GradebookGradeSummary.prototype._print = function(headerHTML, contentHTML) {
  const printWindow = window.open("", "_blank");

  if (!printWindow) {
    alert("Please allow popups for this website to print the document.");
    return;
  }

  printWindow.document.open();
  printWindow.document.write(`
    <!DOCTYPE html>
    <html lang="en">
      <head>
        <title>${document.title}</title>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
      </head>
      <body>
        ${headerHTML}
        ${contentHTML}
      </body>
    </html>
  `);
  printWindow.document.close();

  const href = $("link[rel='stylesheet'][href*='tool.css']").attr("href");
  if (href) {
    printWindow.document.head.insertAdjacentHTML(
      "beforeend",
      `<link rel="stylesheet" type="text/css" href="${href.startsWith("http") ? href : window.location.origin + href}">`
    );
  }

  printWindow.onload = function () {
    setTimeout(() => {
      printWindow.focus();
      printWindow.print();
      printWindow.close();
    }, 100);
  };
};

GradebookGradeSummary.prototype.setupTableSorting = function() {
  const table = this.$content[0]?.querySelector(".gb-summary-grade-panel table");

  if (!table || table.dataset.groupedSorting || !table.querySelector("tbody td:not(:empty)") || DataTable.isDataTable(table)) return;

  table.querySelectorAll("td, th").forEach(node => {
    let sortValue = node.textContent.trim();

    if (node.classList.contains("gb-summary-grade-duedate")) {
      const time = node.dataset.sortKey;
      sortValue = time == 0 ? Number.MAX_SAFE_INTEGER : time;
    } else if (node.classList.contains("gb-summary-grade-score")) {
      sortValue = node.querySelector(".gb-summary-grade-score-raw")?.textContent.trim() || "-1";
    }

    node.setAttribute("data-order", sortValue);
  });

  if (table.tBodies.length > 1) {
    this.setupGroupedTableSorting(table);
    return;
  }

  new DataTable(table, {
    paging: false,
    info: false,
    searching: false,
    order: []
  });
};


GradebookGradeSummary.prototype.setupGroupedTableSorting = function(table) {
  // Category headings and assignment bodies must stay in place for category toggles.
  const groups = Array.from(table.tBodies)
    .filter(body => body.classList.contains("gb-summary-assignments-tbody"))
    .map(body => ({ body, rows: Array.from(body.rows) }));
  const collator = new Intl.Collator(sakai.locale.userLanguage, { numeric: true, sensitivity: "base" });
  const headers = Array.from(table.tHead.rows[0].cells);
  table.dataset.groupedSorting = "true";
  // Use the same sort indicators as the ungrouped DataTable.
  table.classList.add("dataTable");

  headers.forEach((header, columnIndex) => {
    header.classList.add("dt-orderable-asc", "dt-orderable-desc");
    const button = document.createElement("button");
    button.type = "button";
    button.className = "d-flex w-100 justify-content-between gap-1 bg-transparent border-0 p-0 text-reset text-start fw-bold";
    button.append(...header.childNodes);
    const icon = document.createElement("span");
    icon.className = "dt-column-order";
    icon.setAttribute("aria-hidden", "true");
    button.append(icon);
    header.append(button);

    button.addEventListener("click", () => {
      const previous = header.getAttribute("aria-sort");
      const direction = previous === "ascending" ? "descending" : previous === "descending" ? null : "ascending";
      headers.forEach(other => {
        other.removeAttribute("aria-sort");
        other.classList.remove("dt-ordering-asc", "dt-ordering-desc");
      });
      if (direction) {
        header.setAttribute("aria-sort", direction);
        header.classList.add(direction === "ascending" ? "dt-ordering-asc" : "dt-ordering-desc");
      }

      groups.forEach(({ body, rows }) => {
        const sorted = rows.slice();
        if (direction) {
          sorted.sort((left, right) => {
            const a = left.cells[columnIndex].dataset.order;
            const b = right.cells[columnIndex].dataset.order;
            const comparison = a !== "" && b !== "" && Number.isFinite(Number(a)) && Number.isFinite(Number(b))
              ? Number(a) - Number(b)
              : collator.compare(a, b);
            return direction === "ascending" ? comparison : -comparison;
          });
        }
        sorted.forEach(row => body.append(row));
      });
    });
  });
};


GradebookGradeSummary.prototype.positionModalAtTop = function($modal) {
    // position the modal at the top of the viewport
    $modal.closest('.gb-modal-dialog').css('margin-top', '30px');
};


var GradebookGradeSummaryUtils = {
  clearBlur: function() {
    $(".gb-blur").removeClass("gb-blur");
  }
};
