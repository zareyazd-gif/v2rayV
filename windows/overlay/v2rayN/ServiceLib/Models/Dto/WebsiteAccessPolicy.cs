namespace ServiceLib.Models.Dto;

/// <summary>Website-only routing presets, explicitly applied by the user.</summary>
public static class WebsiteAccessPolicy
{
    public static string PresetId(bool include) => include ? "smart-website-include-v1" : "smart-website-exclude-v1";

    public static List<string>? Parse(string? input)
    {
        var hosts = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var entries = System.Text.RegularExpressions.Regex.Split(input ?? "", @"[\s,;]+")
            .Where(s => !string.IsNullOrWhiteSpace(s)).ToList();
        if (entries.Count == 0 || entries.Count > 200) return null;
        foreach (var entry in entries)
        {
            var url = entry.Contains("://") ? entry : "https://" + entry;
            if (!Uri.TryCreate(url, UriKind.Absolute, out var uri) ||
                (uri.Scheme != "http" && uri.Scheme != "https") || !string.IsNullOrEmpty(uri.UserInfo) ||
                uri.HostNameType != UriHostNameType.Dns) return null;
            var host = uri.IdnHost.TrimEnd('.').ToLowerInvariant();
            if (!host.Contains('.') || host.Length > 253 ||
                host.Split('.').Any(part => !System.Text.RegularExpressions.Regex.IsMatch(part, @"^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")))
                return null;
            // A conventional www URL represents the site's main domain, not only www.
            // Other subdomains are preserved unless they belong to an explicit service family.
            if (host.StartsWith("www.", StringComparison.Ordinal) && host[4..].Contains('.'))
                host = host[4..];
            hosts.Add(host);
        }
        return hosts.OrderBy(s => s, StringComparer.Ordinal).ToList();
    }

    // Local, explicit service catalog. No browsing history, DNS queries or external lookup.
    // Shared providers are included only in proxy-only mode, never silently bypassed.
    private sealed record Family(string[] Domains, string[] Shared);
    private static readonly Family[] Families = [
        new(["instagram.com", "cdninstagram.com", "instagr.am", "ig.me"], ["fbcdn.net", "facebook.com", "facebook.net"]),
        new(["youtube.com", "youtu.be", "youtube-nocookie.com", "googlevideo.com", "ytimg.com", "youtubei.googleapis.com", "youtube.googleapis.com"], ["ggpht.com"]),
        new(["chatgpt.com", "openai.com", "oaistatic.com", "oaiusercontent.com"], []),
        new(["whatsapp.com", "whatsapp.net"], ["fbcdn.net"]),
        new(["telegram.org", "t.me", "telegram.me", "telegra.ph"], []),
        new(["x.com", "twitter.com", "t.co", "twimg.com"], []),
        new(["tiktok.com", "tiktokcdn.com", "tiktokv.com"], []),
        new(["facebook.com", "fb.com", "fb.me", "messenger.com", "fbcdn.net", "facebook.net"], []),
    ];

    private static bool Covers(string root, string host) =>
        host.Equals(root, StringComparison.OrdinalIgnoreCase) ||
        host.EndsWith("." + root, StringComparison.OrdinalIgnoreCase);

    public static List<string> Dependencies(IEnumerable<string> hosts, bool include)
    {
        var roots = hosts.ToList();
        var result = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        foreach (var family in Families)
        {
            // Match only the user's original entries; do not recursively expand shared CDNs.
            if (!roots.Any(h => family.Domains.Any(d => Covers(d, h)))) continue;
            // Keep bypass rules tightly scoped: additional domains can be explicitly entered.
            if (!include) continue;
            foreach (var domain in family.Domains.Concat(family.Shared))
                if (!roots.Any(h => Covers(h, domain))) result.Add(domain);
        }
        return result.OrderBy(x => x, StringComparer.Ordinal).ToList();
    }

    public static List<RulesItem> Build(List<string> hosts, bool include)
    {
        if (hosts.Count == 0) throw new ArgumentException("Empty website list");
        var target = include ? Global.ProxyTag : Global.DirectTag;
        var rules = new List<RulesItem> {
            new() { Id = Utils.GetGuid(false), Domain = hosts.Select(h => "domain:" + h).ToList(),
                OutboundTag = target, Remarks = "سایت‌های انتخابی" }
        };
        var dependencies = Dependencies(hosts, include);
        if (dependencies.Count > 0)
            rules.Add(new RulesItem { Id = Utils.GetGuid(false), Domain = dependencies.Select(h => "domain:" + h).ToList(),
                OutboundTag = target, Remarks = "دامنه‌های وابسته شناخته‌شده" });
        rules.Add(new RulesItem { Id = Utils.GetGuid(false), Network = "tcp,udp",
            OutboundTag = include ? Global.DirectTag : Global.ProxyTag, Remarks = "سایر مقصدها" });
        return rules;
    }
}
