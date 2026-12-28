package local.yueban.independent;

/** Text, illustration and focus targets for one screen, independent of TV resolution. */
final class TvWizardPage {
    final String kind, icon, status, title, body, note, first, firstIcon, second, secondIcon, shortcut;
    final boolean warn, minor, lan;
    final int step, completed;
    final String[][] rows;

    TvWizardPage(int step, int completed, boolean lan, String kind, String icon, String status,
                 String title, String body, String note, String first, String firstIcon,
                 String second, String secondIcon, String[][] rows) {
        this(step,completed,lan,kind,icon,status,title,body,note,first,firstIcon,second,secondIcon,rows,"");
    }
    TvWizardPage(int step, int completed, boolean lan, String kind, String icon, String status,
                 String title, String body, String note, String first, String firstIcon,
                 String second, String secondIcon, String[][] rows, String shortcut) {
        this.shortcut=shortcut;
        this.step=step;
        this.completed=completed;
        this.lan=lan;
        this.kind=kind;
        this.icon=icon;
        this.warn=icon.equals("CircleAlert");
        this.minor=!warn && !icon.equals("CircleCheck") && !icon.equals("Wifi");
        this.status=status;
        this.title=title;
        this.body=body;
        this.note=note;
        this.first=first;
        this.firstIcon=firstIcon;
        this.second=second;
        this.secondIcon=secondIcon;
        this.rows=rows;
    }
}
