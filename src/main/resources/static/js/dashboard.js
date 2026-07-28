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
		var invested = points.map(function (p) {
			return toNumber(p.cumulativeNetExternalInvested);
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
						label: "Накопленные чистые вложения",
						data: invested,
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
								return items.length ? items[0].label : "";
							},
							label: function (ctx) {
								var value = ctx.parsed.y;
								var formatted = value == null ? "—" : value.toFixed(2);
								return ctx.dataset.label + ": " + formatted;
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
