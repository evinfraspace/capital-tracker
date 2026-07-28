(function () {
	function parseHistory(raw) {
		if (raw == null || raw === "null") {
			return null;
		}
		if (typeof raw === "string") {
			try {
				return JSON.parse(raw);
			} catch (e) {
				return null;
			}
		}
		return raw;
	}

	function toNumber(value) {
		if (value == null) {
			return null;
		}
		if (typeof value === "number") {
			return value;
		}
		var parsed = Number(value);
		return Number.isFinite(parsed) ? parsed : null;
	}

	function formatMoney(value) {
		return value == null ? "—" : value.toFixed(2);
	}

	function renderChart(history) {
		var canvas = document.getElementById("portfolioChart");
		var empty = document.getElementById("chartEmpty");
		if (!canvas || typeof Chart === "undefined") {
			return;
		}

		var points = history && Array.isArray(history.points) ? history.points : [];
		if (points.length === 0) {
			canvas.hidden = true;
			if (empty) {
				empty.hidden = false;
			}
			return;
		}

		var labels = points.map(function (p) {
			return p.date;
		});
		var totals = points.map(function (p) {
			return toNumber(p.totalValue);
		});
		var baselines = points.map(function (p) {
			return toNumber(p.periodBaseline);
		});

		new Chart(canvas, {
			type: "line",
			data: {
				labels: labels,
				datasets: [
					{
						label: "Стоимость портфеля",
						data: totals,
						borderColor: "#1f5f8b",
						backgroundColor: "rgba(31, 95, 139, 0.12)",
						tension: 0.15,
						spanGaps: true
					},
					{
						label: "Капитал без результата периода",
						data: baselines,
						borderColor: "#6b7280",
						backgroundColor: "rgba(107, 114, 128, 0.08)",
						tension: 0.15,
						spanGaps: true
					}
				]
			},
			options: {
				responsive: true,
				maintainAspectRatio: true,
				interaction: {
					mode: "index",
					intersect: false
				},
				scales: {
					x: {
						title: { display: true, text: "Дата" }
					},
					y: {
						title: { display: true, text: "Сумма" }
					}
				},
				plugins: {
					tooltip: {
						callbacks: {
							title: function (items) {
								return items.length ? "Дата: " + items[0].label : "";
							},
							afterBody: function (items) {
								if (!items.length) {
									return [];
								}
								var index = items[0].dataIndex;
								var point = points[index];
								if (!point) {
									return [];
								}
								return [
									"Стоимость портфеля: " + formatMoney(toNumber(point.totalValue)),
									"Базовый капитал: " + formatMoney(toNumber(point.periodBaseline)),
									"Накопленный инвестиционный результат: "
										+ formatMoney(toNumber(point.cumulativeInvestmentResult))
								];
							},
							label: function () {
								return null;
							}
						}
					}
				}
			}
		});
	}

	var history = parseHistory(window.PORTFOLIO_HISTORY);
	if (document.getElementById("portfolioChart")) {
		renderChart(history);
	}
})();
