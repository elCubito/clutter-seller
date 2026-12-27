# Saving the forms of OLX and Vinted

> Needed only for Vinted, or if the old extension in `extension/` is ever developed again. The values of OLX have already
> been read from its form, and Claude in Chrome fills it in without a saved copy.

The extension finds fields by their labels. The labels in `extension/src/content/forms/` and the limits and names in
`clutter.marketplaces` (`src/main/resources/application.yml`) are, except for OLX, assumptions until checked against the
real forms. This takes a saved copy of each form, made by hand.

1. Log in, open the "add listing" form and pick a category, so that all the fields appear. Do not enter anything
   personal and do not publish.
2. Open every custom dropdown that matters (condition, parcel size) before copying: many of them put their options
   into the page only while they are open. Save one copy per opened dropdown.
3. Press F12, go to **Elements**, right-click the `<html>` line and choose **Copy → Copy outerHTML**.
4. Paste it into a file, e.g. `olx-form.html`.
5. Remove private data **before** the file gets into the repository, because the repository is public:
   - all `<script>` elements (they contain account data and tokens),
   - name, e-mail, phone number, location, user id, links to the profile and avatar,
   - hidden inputs and `<meta>` elements with tokens (search for `token`, `csrf`, `session`, `user`).
6. Put the file into `extension/test/fixtures/`.

If in doubt, leave the file outside the repository and let Claude Code clean a local copy first.
