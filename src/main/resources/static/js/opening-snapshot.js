(function () {
	var cashContainer = document.getElementById("cash-rows");
	var positionContainer = document.getElementById("position-rows");
	var cashTemplate = document.getElementById("cash-row-template");
	var positionTemplate = document.getElementById("position-row-template");
	var addCashButton = document.getElementById("add-cash-row");
	var addPositionButton = document.getElementById("add-position-row");

	if (!cashContainer || !positionContainer || !cashTemplate || !positionTemplate) {
		return;
	}

	function cloneTemplate(template, index) {
		var fragment = template.content.cloneNode(true);
		var root = fragment.querySelector("[data-row]");
		Array.prototype.forEach.call(fragment.querySelectorAll("[name]"), function (el) {
			el.name = el.name.replace("__INDEX__", String(index));
		});
		return root;
	}

	function reindexRows(container, prefix) {
		var rows = container.querySelectorAll("[data-row]");
		Array.prototype.forEach.call(rows, function (row, index) {
			Array.prototype.forEach.call(row.querySelectorAll("[name]"), function (el) {
				el.name = el.name.replace(
					new RegExp("^" + prefix + "\\[\\d+]"),
					prefix + "[" + index + "]"
				);
			});
		});
	}

	function reindexCashRows() {
		reindexRows(cashContainer, "cashBalances");
	}

	function reindexPositionRows() {
		reindexRows(positionContainer, "positions");
	}

	function updateCurrencyHint(select) {
		if (!select) {
			return;
		}
		var row = select.closest("[data-row]");
		if (!row) {
			return;
		}
		var hint = row.querySelector('[data-role="instrument-currency-hint"]');
		if (!hint) {
			return;
		}
		var option = select.options[select.selectedIndex];
		var currency = option ? option.getAttribute("data-currency") : "";
		hint.textContent = currency ? ("Валюта: " + currency) : "";
	}

	function bindPositionRow(row) {
		var select = row.querySelector('[data-role="instrument-select"]');
		if (!select) {
			return;
		}
		select.addEventListener("change", function () {
			updateCurrencyHint(select);
		});
		updateCurrencyHint(select);
	}

	function addCashRow() {
		var index = cashContainer.querySelectorAll("[data-row]").length;
		var row = cloneTemplate(cashTemplate, index);
		cashContainer.appendChild(row);
		reindexCashRows();
	}

	function removeCashRow(button) {
		var row = button.closest("[data-row]");
		if (!row) {
			return;
		}
		row.remove();
		reindexCashRows();
	}

	function addPositionRow() {
		var index = positionContainer.querySelectorAll("[data-row]").length;
		var row = cloneTemplate(positionTemplate, index);
		positionContainer.appendChild(row);
		bindPositionRow(row);
		reindexPositionRows();
	}

	function removePositionRow(button) {
		var row = button.closest("[data-row]");
		if (!row) {
			return;
		}
		row.remove();
		reindexPositionRows();
	}

	if (addCashButton) {
		addCashButton.addEventListener("click", function (event) {
			event.preventDefault();
			addCashRow();
		});
	}
	if (addPositionButton) {
		addPositionButton.addEventListener("click", function (event) {
			event.preventDefault();
			addPositionRow();
		});
	}

	cashContainer.addEventListener("click", function (event) {
		var button = event.target.closest('[data-action="remove-cash"]');
		if (button) {
			event.preventDefault();
			removeCashRow(button);
		}
	});

	positionContainer.addEventListener("click", function (event) {
		var button = event.target.closest('[data-action="remove-position"]');
		if (button) {
			event.preventDefault();
			removePositionRow(button);
		}
	});

	Array.prototype.forEach.call(positionContainer.querySelectorAll("[data-row]"), bindPositionRow);
})();
