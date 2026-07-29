(function () {
	var hints = {
		DEPOSIT: "DEPOSIT: обязательна сумма (amount). Валюту выбираете свободно. Инструмент не нужен.",
		WITHDRAWAL: "WITHDRAWAL: обязательна сумма (amount). Валюту выбираете свободно.",
		FEE: "FEE: сумма комиссии в amount. Валюта может отличаться от валюты инструмента (если указан).",
		TAX: "TAX: обязательна сумма налога в поле amount.",
		BUY: "BUY: инструмент, количество, цена. Сумма = qty × price. НКД опционален. Settlement = amount + НКД.",
		SELL: "SELL: инструмент, количество, цена. Сумма = qty × price. НКД опционален. Settlement = amount + НКД.",
		DIVIDEND: "DIVIDEND: инструмент и сумма в валюте инструмента.",
		COUPON: "COUPON: инструмент и сумма в валюте инструмента.",
		REDEMPTION: "REDEMPTION: инструмент, количество, цена. НКД опционален."
	};

	var visibility = {
		DEPOSIT: { instrument: false, quantity: false, unitPrice: false, amount: true, fee: false, accruedInterest: false, settlementPreview: false, externalId: true },
		WITHDRAWAL: { instrument: false, quantity: false, unitPrice: false, amount: true, fee: false, accruedInterest: false, settlementPreview: false, externalId: true },
		FEE: { instrument: true, quantity: false, unitPrice: false, amount: true, fee: false, accruedInterest: false, settlementPreview: false, externalId: true },
		TAX: { instrument: false, quantity: false, unitPrice: false, amount: true, fee: false, accruedInterest: false, settlementPreview: false, externalId: true },
		BUY: { instrument: true, quantity: true, unitPrice: true, amount: true, fee: true, accruedInterest: true, settlementPreview: true, externalId: true },
		SELL: { instrument: true, quantity: true, unitPrice: true, amount: true, fee: true, accruedInterest: true, settlementPreview: true, externalId: true },
		DIVIDEND: { instrument: true, quantity: false, unitPrice: false, amount: true, fee: true, accruedInterest: false, settlementPreview: false, externalId: true },
		COUPON: { instrument: true, quantity: false, unitPrice: false, amount: true, fee: true, accruedInterest: false, settlementPreview: false, externalId: true },
		REDEMPTION: { instrument: true, quantity: true, unitPrice: true, amount: true, fee: true, accruedInterest: true, settlementPreview: true, externalId: true }
	};

	var instrumentTypes = { BUY: true, SELL: true, DIVIDEND: true, COUPON: true, REDEMPTION: true };

	var typeSelect = document.getElementById("op-type");
	var hint = document.getElementById("op-hint");
	var amountHint = document.getElementById("amount-hint");
	var instrumentSelect = document.getElementById("op-instrument");
	var currencySelect = document.querySelector('select[name="currency"]');
	var qtyInput = document.querySelector('input[name="quantity"]');
	var priceInput = document.querySelector('input[name="unitPrice"]');
	var amountInput = document.querySelector('input[name="amount"]');
	var accruedInput = document.getElementById("op-accrued");
	var settlementPreview = document.getElementById("op-settlement-preview");
	var instrumentHint = document.getElementById("instrument-currency-hint");

	if (!typeSelect || !hint) {
		return;
	}

	function fieldRoot(name) {
		return document.querySelector('[data-field="' + name + '"]');
	}

	function inputsIn(root) {
		if (!root) {
			return [];
		}
		return Array.prototype.slice.call(root.querySelectorAll("input, select, textarea"));
	}

	function setVisible(name, visible) {
		var root = fieldRoot(name);
		if (!root) {
			return;
		}
		root.hidden = !visible;
		inputsIn(root).forEach(function (el) {
			if (el.id === "op-settlement-preview") {
				return;
			}
			if (visible) {
				el.disabled = false;
			} else {
				el.disabled = true;
				el.removeAttribute("required");
				if (el.tagName === "SELECT") {
					el.value = "";
				} else if (el.id !== "op-settlement-preview") {
					el.value = "";
				}
			}
		});
	}

	function parseNum(el) {
		if (!el || !el.value) {
			return null;
		}
		var n = Number(el.value);
		return isFinite(n) ? n : null;
	}

	function updateSettlementPreview() {
		if (!settlementPreview) {
			return;
		}
		var type = typeSelect.value;
		if (type !== "BUY" && type !== "SELL" && type !== "REDEMPTION") {
			settlementPreview.value = "";
			return;
		}
		var amount = parseNum(amountInput);
		if ((type === "BUY" || type === "SELL") && (amount == null)) {
			var q = parseNum(qtyInput);
			var p = parseNum(priceInput);
			if (q != null && p != null) {
				amount = Math.round(q * p * 100) / 100;
			}
		}
		var accrued = parseNum(accruedInput) || 0;
		if (amount == null) {
			settlementPreview.value = "";
			return;
		}
		settlementPreview.value = (Math.round((amount + accrued) * 100) / 100).toFixed(2);
	}

	function syncCurrencyFromInstrument() {
		var type = typeSelect.value;
		if (!instrumentTypes[type] || !instrumentSelect || !currencySelect) {
			if (instrumentHint) {
				instrumentHint.textContent = "";
			}
			return;
		}
		var opt = instrumentSelect.options[instrumentSelect.selectedIndex];
		if (!opt || !opt.value) {
			if (instrumentHint) {
				instrumentHint.textContent = "";
			}
			return;
		}
		var cur = opt.getAttribute("data-currency");
		if (cur) {
			currencySelect.value = cur;
			if (instrumentHint) {
				instrumentHint.textContent = "Валюта операции подставлена из инструмента: " + cur;
			}
		}
	}

	function updateForm() {
		var type = typeSelect.value;
		hint.textContent = hints[type] || "Выберите тип операции.";
		var rules = visibility[type] || {};
		["instrument", "quantity", "unitPrice", "amount", "fee", "accruedInterest", "settlementPreview", "externalId"].forEach(function (name) {
			setVisible(name, rules[name] !== false);
		});
		if (amountHint) {
			if (type === "BUY" || type === "SELL") {
				amountHint.hidden = false;
				amountHint.textContent = "Необязательно: сервер вычисляет сумму как quantity × unitPrice.";
			} else {
				amountHint.hidden = true;
				amountHint.textContent = "";
			}
		}
		syncCurrencyFromInstrument();
		updateSettlementPreview();
	}

	typeSelect.addEventListener("change", updateForm);
	if (instrumentSelect) {
		instrumentSelect.addEventListener("change", function () {
			syncCurrencyFromInstrument();
		});
	}
	[qtyInput, priceInput, amountInput, accruedInput].forEach(function (el) {
		if (el) {
			el.addEventListener("input", updateSettlementPreview);
		}
	});
	updateForm();
})();
