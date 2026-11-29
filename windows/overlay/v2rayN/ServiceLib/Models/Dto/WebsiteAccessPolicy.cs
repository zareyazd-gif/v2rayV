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
            hosts.Add(host);
        }
        return hosts.OrderBy(s => s, StringComparer.Ordinal).ToList();
    }

    public static List<RulesItem> Build(List<string> hosts, bool include)
    {
        if (hosts.Count == 0) throw new ArgumentException("Empty website list");
        return [
            new RulesItem { Id = Utils.GetGuid(false), Domain = hosts.Select(h => "domain:" + h).ToList(),
                OutboundTag = include ? Global.ProxyTag : Global.DirectTag, Remarks = "سایت‌های انتخابی" },
            new RulesItem { Id = Utils.GetGuid(false), Network = "tcp,udp",
                OutboundTag = include ? Global.DirectTag : Global.ProxyTag, Remarks = "سایر مقصدها" }
        ];
    }
}
