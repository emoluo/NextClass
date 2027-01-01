# 课表与日程导入

打开设置中的「导入或恢复」，选择 UTF-8 文件。核对预览中的新增、重复、重叠和移除数量。替换前先导出完整备份。

## 每周课程

[示例课表](../app/src/main/assets/example.json) 使用 version 1。文件里的日期固定，应用内「载入示例课表」会把起始周调整为本周。导入前可改为自己的学期。

| 字段 | 约束 |
|---|---|
| semester.startDate | 第 1 周的周一，YYYY-MM-DD |
| semester.totalWeeks | 1 到 60 |
| courses[].id | 每门课唯一的非空字符串 |
| name、room | 课程名、地点，均必填 |
| dayOfWeek | 周一到周日对应 1 到 7 |
| startTime、endTime | HH:mm，结束晚于开始 |
| startWeek、endWeek | 从 1 开始，含首尾周 |
| weekPattern | ALL 每周、ODD 单周、EVEN 双周 |

## 指定日期日程

```json
{
  "version": 3,
  "type": "events",
  "events": [
    {
      "id": "demo-observatory",
      "title": "观星夜",
      "date": "2027-03-12",
      "start": "23:30",
      "end": "00:30",
      "reminders": [10]
    }
  ]
}
```

时间使用手机本地时区，结束早于开始表示跨夜。全天项目填写 `"allDay": true` 并省略两个时间。提醒单位为提前分钟。文件最多 8 MiB，最多 10000 项日程。一次性日程可用 [JSON](../app/src/test/resources/NextClass-Example.json) 或 [ICS](../app/src/test/resources/NextClass-Example.ics) 示例测试。第三方 ICS 的高级重复规则可能无法导入。

完整迁移使用设置里的 JSON 完整备份。它包含课表、调停课、日程与日历偏好，不含 AI 数据、系统权限或引导中的默认上课时段。
