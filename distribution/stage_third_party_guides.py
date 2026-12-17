"""Stage the public self-install instructions without changing internal guide inputs."""
import json
from pathlib import Path
import sys


PROJECT_HOME = "https://cnb.cool/madebykovo/yueban-anzhuo"
PUBLIC_SUPPORT_LINKS = {
    "project": PROJECT_HOME,
    "share": PROJECT_HOME + "/-/releases",
    "feedback": PROJECT_HOME + "/-/issues",
    "github": "",
}


def write_asset(root, name, value):
    path = root / name
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def stage(source, output):
    if source.resolve() == output.resolve():
        raise ValueError("Expected a separate generated assets directory")
    guide = json.loads((source / "remote-guide.json").read_text(encoding="utf-8"))
    topics = {topic["id"]: topic for topic in guide}
    if "activate" in topics or not {"wireless","pair"} <= topics.keys():
        raise ValueError("Expected wireless pairing without legacy activation")
    if {"edenInstall", "eden", "classic"} & topics.keys():
        raise ValueError("Retired simulator setup topic in public guide")
    manager = topics.get("shizuku", {})
    pages = manager.get("pages", [])
    if (len(topics) != len(guide) or manager.get("selfInstall") is not True
            or len(pages) != 1 or pages[0].get("action") or not pages[0].get("text", "").strip()
            or any(page.get("action") in {"installShizuku", "activateDisplayHelper"}
                   for topic in guide for page in topic["pages"])):
        raise ValueError("Expected one read-only Shizuku self-install guide")
    write_asset(output, "remote-guide.json", guide)

    config = json.loads((source / "support/config.json").read_text(encoding="utf-8"))
    config.update(PUBLIC_SUPPORT_LINKS)
    write_asset(output, "support/config.json", config)


if __name__ == "__main__":
    stage(Path(sys.argv[1]), Path(sys.argv[2]))
