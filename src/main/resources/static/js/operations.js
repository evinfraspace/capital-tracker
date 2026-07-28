(function () {
	var hints = {
		DEPOSIT: "DEPOSIT: обязательна сумма (amount). Инструмент, количество и цена не нужны.",
		WITHDRAWAL: "WITHDRAWAL: обязательна сумма (amount). Инструмент, количество и цена не нужны.",
		FEE: "FEE: обязательна сумма комиссии в поле amount. Отдельное поле fee не используется.",
		TAX: "TAX: обязательна сумма налога в поле amount.",
		BUY: "BUY: обязательны инструмент, количество и цена. Сумма = qty × price (можно не заполнять). Комиссия — опционально.",
		SELL: "SELL: обязательны инструмент, количество и цена. Сумма = qty × price (можно не заполнять). Комиссия — опционально.",
		DIVIDEND: "DIVIDEND: обязательны инструмент и сумма. Количество/цена не нужны. Комиссия — опционально.",
		COUPON: "COUPON: обязательны инструмент и сумма. Количество/цена не нужны. Комиссия — опционально.",
		REDEMPTION: "REDEMPTION: обязательны инструмент, количество и цена. Комиссия — опционально."
	};

	var visibility = {
		DEPOSIT: { instrument: false, quantity: false, unitPrice: false, amount: true, fee: false, externalId: true },
		WITHDRAWAL: { instrument: false, quantity: false, unitPrice: false, amount: true, fee: false, externalId: true },
		FEE: { instrument: false, quantity: false, unitPrice: false, amount: true, fee: false, externalId: true },
		TAX: { instrument: false, quantity: false, unitPrice: false, amount: true, fee: false, externalId: true },
		BUY: { instrument: true, quantity: true, unitPrice: true, amount: true, fee: true, externalId: true },
		SELL: { instrument: true, quantity: true, unitPrice: true, amount: true, fee: true, externalId: true },
		DIVIDEND: { instrument: true, quantity: false, unitPrice: false, amount: true, fee: true, externalId: true },
		COUPON: { instrument: true, quantity: false, unitPrice: false, amount: true, fee: true, externalId: true },
		REDEMPTION: { instrument: true, quantity: true, unitPrice: true, amount: true, fee: true, externalId: true }
	};

	var typeSelect = document.getElementById("op-type");
	var hint = document.getElementById("op-hint");
	var amountHint = document.getElementById("amount-hint");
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
			if (visible) {
				el.disabled = false;
			} else {
				el.disabled = true;
				el.removeAttribute("required");
				if (el.tagName === "SELECT") {
					el.value = "";
				} else {
					el.value = "";
				}
			}
		});
	}

	function updateForm() {
		var type = typeSelect.value;
		hint.textContent = hints[type] || "Выберите тип операции.";
		var rules = visibility[type] || {};
		["instrument", "quantity", "unitPrice", "amount", "fee", "externalId"].forEach(function (name) {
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
	}

	typeSelect.addEventListener("change", updateForm);
	updateForm();
})();
