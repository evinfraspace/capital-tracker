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

	var typeSelect = document.getElementById("op-type");
	var hint = document.getElementById("op-hint");
	if (!typeSelect || !hint) {
		return;
	}

	function updateHint() {
		var type = typeSelect.value;
		hint.textContent = hints[type] || "Выберите тип операции.";
	}

	typeSelect.addEventListener("change", updateHint);
	updateHint();
})();
