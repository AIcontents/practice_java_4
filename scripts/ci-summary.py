#!/usr/bin/env python3
"""Печатает Markdown-сводку по тестам (JUnit XML) и покрытию (JaCoCo XML) для GitHub Actions.

Использование (из корня проекта после ./gradlew build):
    python3 scripts/ci-summary.py >> "$GITHUB_STEP_SUMMARY"
"""
import glob
import xml.etree.ElementTree as ET

TEST_RESULTS = "build/test-results/test/*.xml"
JACOCO_XML = "build/reports/jacoco/test/jacocoTestReport.xml"


def tests_summary():
    total = failed = skipped = 0
    for path in glob.glob(TEST_RESULTS):
        root = ET.parse(path).getroot()
        total += int(root.get("tests", 0))
        failed += int(root.get("failures", 0)) + int(root.get("errors", 0))
        skipped += int(root.get("skipped", 0))
    return total, failed, skipped


def percent(counter):
    covered, missed = int(counter.get("covered")), int(counter.get("missed"))
    return 100.0 * covered / (covered + missed) if covered + missed else 100.0


def line_counter(element):
    for counter in element.findall("counter"):
        if counter.get("type") == "LINE":
            return counter
    return None


def main():
    total, failed, skipped = tests_summary()
    print("## Результаты тестов")
    if total == 0:
        print("Отчёты о тестах не найдены (сборка завершилась до запуска тестов).")
    else:
        print(f"Всего: **{total}**, успешно: **{total - failed - skipped}**, "
              f"упало: **{failed}**, пропущено: **{skipped}**")

    print()
    print("## Покрытие кода (JaCoCo, строки)")
    try:
        root = ET.parse(JACOCO_XML).getroot()
    except (OSError, ET.ParseError):
        print("Отчёт JaCoCo не найден.")
        return
    total_line = line_counter(root)
    if total_line is not None:
        print(f"Итого: **{percent(total_line):.1f}%**")
        print()
    print("| Пакет | Покрытие строк |")
    print("|---|---|")
    for package in sorted(root.findall("package"), key=lambda p: p.get("name")):
        counter = line_counter(package)
        if counter is not None:
            print(f"| `{package.get('name').replace('/', '.')}` | {percent(counter):.1f}% |")


if __name__ == "__main__":
    main()
