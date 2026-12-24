const panel = document.querySelector('[data-reference]');
panel.parentElement.addEventListener('toggle', async () => {
    if (!panel.parentElement.open || panel.dataset.loaded) return;
    panel.textContent = '正在查询…';
    try {
        const response = await fetch('/api/activities/' + panel.dataset.reference + '/budget-reference');
        if (!response.ok || response.redirected) throw Error();
        const {data} = await response.json();
        panel.textContent = data.length ? '' : '没有可参考的同类归档活动。';
        for (const report of data) {
            const heading = document.createElement('h3');
            heading.textContent = report.activities[0].name;
            const table = document.createElement('table');
            const header = table.createTHead().insertRow();
            for (const label of ['类别','批准预算（元）','实支（元）','偏差（元）']) {
                const th = document.createElement('th');
                th.textContent = label;
                header.append(th);
            }
            const body = table.createTBody();
            for (const item of [...report.categories,report.total]) {
                const row = body.insertRow();
                for (const field of [item.name,item.budget,item.spent,(item.variance>0?'+':'')+item.variance])
                    row.insertCell().textContent = field;
            }
            panel.append(heading,table);
        }
        panel.dataset.loaded = '1';
    } catch {
        panel.textContent = '暂时无法读取历史记录，请刷新重试。';
    }
});
