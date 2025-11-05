package scraper;

public class Senator {
    public String name = "";
    public String title = "";
    public String position = "";
    public String party = "";
    public String address = "";
    public String phone = "";
    public String email = "";
    public String url = "";

    public Senator() {}

    @Override
    public String toString() {
        return String.format("Senator{name='%s', title='%s', position='%s', party='%s', email='%s', phone='%s', url='%s'}",
                name, title, position, party, email, phone, url);
    }
}
